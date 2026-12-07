package com.example.cinema.booking.events;

import com.example.cinema.platform.RequestIdFilter;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

/**
 * Puts a "booking confirmed" message in Kafka. Fire and forget: the booking is already saved and paid,
 * so if Kafka is down we log it and the customer still gets the booking (only the notification is missed).
 *
 * KNOWN GAP (a real fix is the "outbox" pattern, not built): if this app stops right after saving the
 * booking and before the message is sent, the message is lost.
 */
@Component
public class BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(BookingEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final String topic;

    public BookingEventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper mapper,
                                 @Value("${booking.events.topic}") String topic) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.topic = topic;
    }

    public void bookingConfirmed(String bookingId, Long movieId, String movieTitle, int seats, int amount,
                                 String customerId, String requestId) {
        try {
            BookingEvent event = BookingEvent.confirmed(bookingId, movieId, movieTitle, seats, amount, customerId);
            // key = booking id: messages with the same key always go to the same partition (kept in order)
            ProducerRecord<String, String> record = new ProducerRecord<>(topic, bookingId, mapper.writeValueAsString(event));
            // the request id travels with the message, so the logs of both services can be joined
            record.headers().add(RequestIdFilter.HEADER, requestId.getBytes(StandardCharsets.UTF_8));
            // send() is asynchronous: the answer (or the error) comes later on another thread
            kafka.send(record).whenComplete((result, error) -> {
                if (error != null) {
                    log.error("EVENT NOT SENT: booking {} [{}] could not be written to topic {}: {}",
                            bookingId, requestId, topic, error.toString());
                } else {
                    log.info("EVENT SENT: booking {} [{}] topic={} partition={} offset={}", bookingId, requestId, topic,
                            result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
                }
            });
        } catch (RuntimeException e) {
            log.error("EVENT NOT SENT: booking {} [{}]: {}", bookingId, requestId, e.toString());
        }
    }
}
