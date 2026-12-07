package com.example.cinema.notification;

import java.time.Instant;

/**
 * The message booking-service writes to Kafka. This is OUR OWN copy of the shape (the "contract"):
 * services do not share Java classes. Fields we do not know yet are ignored when reading.
 */
public record BookingEvent(String eventId, String type, String bookingId, Long movieId, String movieTitle,
                           int seats, int amount, Instant occurredAt, String customerId) {
}
