package com.example.cinema.notification;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the reader without Kafka: we hand it a ConsumerRecord by hand and read what it logs. */
class BookingEventListenerTest {

    private static final String JSON = """
            {"eventId":"e-1","type":"BOOKING_CONFIRMED","bookingId":"b-1","movieId":2,
             "movieTitle":"Batman","seats":2,"amount":400,"occurredAt":"2026-12-07T10:00:00Z"}""";

    private BookingEventListener listener;
    private ListAppender<ILoggingEvent> logs;
    private Logger logger;

    @BeforeEach
    void setUp() {
        listener = new BookingEventListener(JsonMapper.builder().build());
        logger = (Logger) LoggerFactory.getLogger(BookingEventListener.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("booking-events", 0, 0L, "b-1", value);
    }

    private List<String> messages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    void goodMessageSendsTheNotification() {
        listener.onMessage(record(JSON));

        assertEquals(1, messages().size());
        assertTrue(messages().get(0).startsWith("NOTIFICATION to customer: booking b-1 confirmed"));
        assertTrue(messages().get(0).contains("Batman"));
    }

    @Test
    void sameEventTwiceNotifiesOnlyOnce() {
        listener.onMessage(record(JSON));
        listener.onMessage(record(JSON));      // Kafka delivered it again

        assertEquals(2, messages().size());
        assertTrue(messages().get(0).startsWith("NOTIFICATION"));
        assertTrue(messages().get(1).startsWith("SKIPPED repeated event e-1"));
    }

    @Test
    void unreadableMessageIsSkippedNotThrown() {
        assertDoesNotThrow(() -> listener.onMessage(record("this is not json")));

        assertTrue(messages().get(0).startsWith("SKIPPED unreadable message"));
    }

    @Test
    void messageWithoutIdsIsSkipped() {
        listener.onMessage(record("{\"type\":\"BOOKING_CONFIRMED\",\"movieTitle\":\"Batman\",\"seats\":2,\"amount\":400}"));

        assertTrue(messages().get(0).startsWith("SKIPPED message without eventId or bookingId"));
    }

    @Test
    void requestIdFromTheHeaderIsInTheLogContextAndRemovedAfterwards() {
        ConsumerRecord<String, String> record = record(JSON);
        record.headers().add("X-Request-Id", "req-123".getBytes(StandardCharsets.UTF_8));

        listener.onMessage(record);

        assertEquals("req-123", logs.list.get(0).getMDCPropertyMap().get("requestId"));
        assertNull(MDC.get("requestId"));      // cleaned up for the next message
    }

    @Test
    void unsafeRequestIdHeaderIsReplacedByNone() {
        ConsumerRecord<String, String> record = record(JSON);
        record.headers().add("X-Request-Id", "bad id\nINFO fake line".getBytes(StandardCharsets.UTF_8));

        listener.onMessage(record);

        assertEquals("none", logs.list.get(0).getMDCPropertyMap().get("requestId"));
    }
}
