package com.example.cinema.booking.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The MESSAGE that booking-service puts in Kafka when a booking is confirmed.
 * Other services only read it. notification-service has its OWN copy of this record on purpose:
 * services do not share Java classes, they share only the JSON shape (the "contract").
 * Only ADD fields later, never rename or remove one, or old readers break.
 */
public record BookingEvent(String eventId, String type, String bookingId, Long movieId, String movieTitle,
                           int seats, int amount, Instant occurredAt, String customerId) {

    public static final String CONFIRMED = "BOOKING_CONFIRMED";

    /** eventId lets a reader notice the same message twice (Kafka can deliver a message more than once). */
    public static BookingEvent confirmed(String bookingId, Long movieId, String movieTitle, int seats, int amount,
                                         String customerId) {
        return new BookingEvent(UUID.randomUUID().toString(), CONFIRMED, bookingId, movieId, movieTitle,
                seats, amount, Instant.now(), customerId);
    }
}
