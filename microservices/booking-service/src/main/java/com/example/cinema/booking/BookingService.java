package com.example.cinema.booking;

import com.example.cinema.booking.client.MovieClient;
import com.example.cinema.booking.client.MovieDto;
import com.example.cinema.booking.client.PaymentClient;
import com.example.cinema.booking.client.PaymentRequest;
import com.example.cinema.booking.client.PaymentResult;
import com.example.cinema.booking.client.ReserveRequest;
import com.example.cinema.booking.client.ServiceTokenProvider;
import com.example.cinema.booking.events.BookingEventPublisher;
import com.example.cinema.platform.ApiException;
import com.example.cinema.platform.RequestIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * ORCHESTRATION: this service is the boss of a booking. It calls the other services in order and
 * decides what to undo when a step fails (a small "saga"):
 *
 *   1. get the movie (price)            nothing to undo yet
 *   2. reserve the seats                undo = release the seats
 *   3. charge the payment               (with our own SERVICE token) if declined or not available: release the seats (compensation)
 *   4. save the booking as CONFIRMED
 *   (the customer id comes from the login token and is saved in the booking and in the message)
 *   5. tell the others through Kafka (fire and forget, never fails the booking)
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final long PAISE_PER_RUPEE = 100;

    private final MovieClient movieClient;
    private final PaymentClient paymentClient;
    private final ServiceTokenProvider serviceTokens;
    private final BookingRepository repository;
    private final BookingRules rules;
    private final BookingEventPublisher events;

    public BookingService(MovieClient movieClient, PaymentClient paymentClient, ServiceTokenProvider serviceTokens,
                          BookingRepository repository, BookingRules rules, BookingEventPublisher events) {
        this.movieClient = movieClient;
        this.paymentClient = paymentClient;
        this.serviceTokens = serviceTokens;
        this.repository = repository;
        this.rules = rules;
        this.events = events;
    }

    /** customerId = who is logged in (the "sub" of the token). The controller reads it, never the client's body. */
    public Booking book(CreateBookingRequest request, String customerId) {
        if (request.seats() > rules.maxSeatsPerBooking()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_SEATS",
                    "You can book at most " + rules.maxSeatsPerBooking() + " seats at once");
        }
        String bookingId = UUID.randomUUID().toString();
        // read here, in the request thread: the circuit breaker calls run in another thread
        String requestId = Objects.toString(MDC.get(RequestIdFilter.MDC_KEY), "none");

        // 1. movie and price (a 404 or an outage ends the booking here, nothing to undo)
        MovieDto movie = movieClient.getMovie(request.movieId(), requestId);
        int amount = movie.price() * request.seats();

        // 2. reserve the seats (409 NOT_ENOUGH_SEATS ends the booking here, nothing to undo)
        movieClient.reserve(new ReserveRequest(bookingId, movie.id(), request.seats()), requestId);

        Booking booking = new Booking(bookingId, customerId, movie.id(), movie.title(), request.seats(), amount,
                BookingStatus.FAILED, "in progress", Instant.now());

        // 3. charge the payment
        PaymentResult payment;
        try {
            // money goes in paise (1 rupee = 100 paise): whole numbers, never decimals
            long amountMinor = Math.multiplyExact((long) amount, PAISE_PER_RUPEE);
            payment = paymentClient.pay(new PaymentRequest(bookingId, customerId, amountMinor, "INR"), requestId,
                    serviceTokens.bearer());
        } catch (ApiException e) {
            fail(booking, BookingStatus.FAILED, e.getCode(), requestId);
            throw e;
        }
        if (!payment.approved()) {
            fail(booking, BookingStatus.PAYMENT_DECLINED, "Payment declined: " + payment.message(), requestId);
            throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "PAYMENT_DECLINED",
                    "Payment declined (" + payment.message() + "). Your seats were released. Booking id: " + bookingId);
        }

        // 4. done
        Booking confirmed = booking.withStatus(BookingStatus.CONFIRMED, "Paid, payment id " + payment.paymentId());
        repository.save(confirmed);
        log.info("Booking {} confirmed: {} x {} = {}", bookingId, movie.title(), request.seats(), amount);

        // 5. a message for the others (notification-service reads it). It never fails the booking.
        events.bookingConfirmed(bookingId, movie.id(), movie.title(), request.seats(), amount, customerId, requestId);
        return confirmed;
    }

    /** An ADMIN may read any booking. A normal user may read only their own. */
    public Booking get(String id, String customerId, boolean admin) {
        Booking booking = repository.find(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", "No booking with id " + id));
        if (!admin && !Objects.equals(booking.customerId(), customerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_YOUR_BOOKING", "This booking belongs to another customer");
        }
        return booking;
    }

    public List<Booking> list() {
        return repository.all();
    }

    /** COMPENSATION: give the seats back. If even that fails, mark the booking so someone can repair it. */
    private void fail(Booking booking, BookingStatus status, String reason, String requestId) {
        try {
            movieClient.release(booking.id(), requestId);
            repository.save(booking.withStatus(status, reason + ". Seats released."));
        } catch (RuntimeException e) {
            log.error("COMPENSATION FAILED for booking {}: the seats are still held. Needs a repair.", booking.id(), e);
            repository.save(booking.withStatus(BookingStatus.NEEDS_ATTENTION,
                    reason + ". The seats could NOT be released: needs attention."));
        }
    }
}
