package com.example.cinema.booking.events;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests the sender with a fake Kafka: no broker needed. */
class BookingEventPublisherTest {

    private KafkaTemplate<String, String> kafka;
    private ObjectMapper mapper;
    private BookingEventPublisher publisher;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        kafka = mock(KafkaTemplate.class);
        mapper = JsonMapper.builder().build();
        publisher = new BookingEventPublisher(kafka, mapper, "booking-events");
    }

    @SuppressWarnings("unchecked")
    private ProducerRecord<String, String> sendAndCapture() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(new CompletableFuture<>());
        publisher.bookingConfirmed("b-1", 2L, "Batman", 2, 400, "ann", "req-123");
        ArgumentCaptor<ProducerRecord<String, String>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(captor.capture());
        return captor.getValue();
    }

    @Test
    void sendsToTheTopicWithTheBookingIdAsKey() {
        ProducerRecord<String, String> record = sendAndCapture();

        assertEquals("booking-events", record.topic());
        assertEquals("b-1", record.key());                 // same booking = same partition
    }

    @Test
    void messageIsJsonWithTheBookingData() throws Exception {
        JsonNode json = mapper.readTree(sendAndCapture().value());

        assertEquals("BOOKING_CONFIRMED", json.get("type").asString());
        assertEquals("b-1", json.get("bookingId").asString());
        assertEquals("Batman", json.get("movieTitle").asString());
        assertEquals(2, json.get("seats").asInt());
        assertEquals(400, json.get("amount").asInt());
        assertNotNull(json.get("eventId"));                // lets a reader spot a repeat
        assertNotNull(json.get("occurredAt"));
    }

    @Test
    void requestIdTravelsInAHeader() {
        ProducerRecord<String, String> record = sendAndCapture();

        String header = new String(record.headers().lastHeader("X-Request-Id").value(), StandardCharsets.UTF_8);
        assertEquals("req-123", header);
    }

    @SuppressWarnings("unchecked")
    @Test
    void kafkaErrorLaterNeverBreaksTheBooking() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        assertDoesNotThrow(() -> publisher.bookingConfirmed("b-1", 2L, "Batman", 2, 400, "ann", "req-123"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void kafkaErrorRightAwayNeverBreaksTheBooking() {
        when(kafka.send(any(ProducerRecord.class))).thenThrow(new IllegalStateException("cannot reach the broker"));

        assertDoesNotThrow(() -> publisher.bookingConfirmed("b-1", 2L, "Batman", 2, 400, "ann", "req-123"));
    }
}
