package com.example.cinema.booking;

import com.example.cinema.booking.client.MovieClient;
import com.example.cinema.booking.client.MovieDto;
import com.example.cinema.booking.client.PaymentClient;
import com.example.cinema.booking.client.PaymentRequest;
import com.example.cinema.booking.client.PaymentResult;
import com.example.cinema.booking.client.ReservationDto;
import com.example.cinema.booking.client.ServiceTokenProvider;
import com.example.cinema.booking.events.BookingEventPublisher;
import com.example.cinema.platform.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Tests the ORCHESTRATION with fake clients: no network, no other service needed. */
class BookingServiceTest {

    private MovieClient movieClient;
    private PaymentClient paymentClient;
    private ServiceTokenProvider serviceTokens;
    private BookingRepository repository;
    private BookingEventPublisher events;
    private BookingService service;

    @BeforeEach
    void setUp() {
        movieClient = mock(MovieClient.class);
        paymentClient = mock(PaymentClient.class);
        serviceTokens = mock(ServiceTokenProvider.class);
        when(serviceTokens.bearer()).thenReturn("Bearer service-token");
        repository = new BookingRepository();
        events = mock(BookingEventPublisher.class);
        service = new BookingService(movieClient, paymentClient, serviceTokens, repository, new BookingRules(6), events);
        when(movieClient.getMovie(any(), anyString())).thenReturn(new MovieDto(2L, "Batman", 200, 7));
        when(movieClient.reserve(any(), anyString())).thenReturn(new ReservationDto("k", 2L, 2));
    }

    @Test
    void happyPathConfirmsTheBooking() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "CAPTURED", "Paid"));

        Booking booking = service.book(new CreateBookingRequest(2L, 2), "ann");

        assertEquals(BookingStatus.CONFIRMED, booking.status());
        assertEquals(400, booking.amount());                       // 200 x 2 seats
        assertEquals("ann", booking.customerId());                 // who was logged in
        verify(movieClient, never()).release(anyString(), anyString());
        assertEquals(1, repository.all().size());
        // one message for the others, with the booking's own data
        verify(events).bookingConfirmed(eq(booking.id()), eq(2L), eq("Batman"), eq(2), eq(400), eq("ann"), anyString());
    }

    @Test
    void declinedPaymentReleasesTheSeats() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "DECLINED", "Too big"));

        ApiException e = assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 2), "ann"));

        assertEquals(HttpStatus.PAYMENT_REQUIRED, e.getStatus());
        assertEquals("PAYMENT_DECLINED", e.getCode());
        verify(movieClient).release(anyString(), anyString());     // the undo step ran
        assertEquals(BookingStatus.PAYMENT_DECLINED, repository.all().get(0).status());
        verifyNoInteractions(events);                              // no message for a booking that did not happen
    }

    @Test
    void paymentServiceDownReleasesTheSeats() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_SERVICE_UNAVAILABLE", "down"));

        ApiException e = assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 2), "ann"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatus());
        verify(movieClient).release(anyString(), anyString());
        assertEquals(BookingStatus.FAILED, repository.all().get(0).status());
        verifyNoInteractions(events);
    }

    @Test
    void failedUndoMarksTheBookingNeedsAttention() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "DECLINED", "No"));
        doThrow(new RuntimeException("movie-service is down")).when(movieClient).release(anyString(), anyString());

        assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 2), "ann"));

        Booking saved = repository.all().get(0);
        assertEquals(BookingStatus.NEEDS_ATTENTION, saved.status());
        assertTrue(saved.reason().contains("could NOT be released"));
    }

    @Test
    void notEnoughSeatsStopsBeforePaymentAndSavesNothing() {
        when(movieClient.reserve(any(), anyString())).thenThrow(
                new ApiException(HttpStatus.CONFLICT, "NOT_ENOUGH_SEATS", "Only 1 seat left"));

        ApiException e = assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 2), "ann"));

        assertEquals("NOT_ENOUGH_SEATS", e.getCode());
        verify(paymentClient, never()).pay(any(), anyString(), anyString());    // nobody was charged
        verify(movieClient, never()).release(anyString(), anyString());
        assertTrue(repository.all().isEmpty());
    }

    @Test
    void tooManySeatsIsRejectedBeforeAnyCall() {
        ApiException e = assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 7), "ann"));

        assertEquals("TOO_MANY_SEATS", e.getCode());
        verify(movieClient, never()).getMovie(any(), anyString());
    }

    @Test
    void aUserCanReadTheirOwnBooking() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "CAPTURED", "Paid"));
        Booking booking = service.book(new CreateBookingRequest(2L, 2), "ann");

        assertEquals(booking.id(), service.get(booking.id(), "ann", false).id());
    }

    @Test
    void aUserCannotReadAnotherUsersBooking() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "CAPTURED", "Paid"));
        Booking booking = service.book(new CreateBookingRequest(2L, 2), "ann");

        ApiException e = assertThrows(ApiException.class, () -> service.get(booking.id(), "bob", false));

        assertEquals(HttpStatus.FORBIDDEN, e.getStatus());
        assertEquals("NOT_YOUR_BOOKING", e.getCode());
    }

    @Test
    void anAdminCanReadAnyBooking() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "CAPTURED", "Paid"));
        Booking booking = service.book(new CreateBookingRequest(2L, 2), "ann");

        assertEquals(booking.id(), service.get(booking.id(), "admin", true).id());
    }

    @Test
    void thePaymentIsSentInPaiseWithTheCustomerAndTheServiceToken() {
        when(paymentClient.pay(any(), anyString(), anyString())).thenReturn(new PaymentResult("p1", "k", 40000, "INR", "CAPTURED", "Paid"));

        Booking booking = service.book(new CreateBookingRequest(2L, 2), "ann");

        // 200 rupees x 2 seats = 400 rupees = 40000 paise
        verify(paymentClient).pay(eq(new PaymentRequest(booking.id(), "ann", 40000, "INR")), anyString(), eq("Bearer service-token"));
    }

    @Test
    void ifTheServiceLoginFailsNobodyIsChargedAndTheSeatsAreReleased() {
        when(serviceTokens.bearer()).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE", "login down"));

        ApiException e = assertThrows(ApiException.class, () -> service.book(new CreateBookingRequest(2L, 2), "ann"));

        assertEquals("AUTH_SERVICE_UNAVAILABLE", e.getCode());
        verify(paymentClient, never()).pay(any(), anyString(), anyString());
        verify(movieClient).release(anyString(), anyString());
        assertEquals(BookingStatus.FAILED, repository.all().get(0).status());
    }
}
