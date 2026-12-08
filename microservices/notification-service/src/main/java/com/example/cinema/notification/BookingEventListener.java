package com.example.cinema.notification;

import com.example.cinema.platform.RequestIdFilter;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the messages of the topic one by one. "Sending the email" is only a log line here.
 *
 * Kafka gives AT LEAST ONCE: after a crash or a rebalance the same message can arrive twice.
 * So the reader must be safe to repeat: it remembers the last event ids and skips a repeat
 * (the same idea as the idempotency key in payment-service).
 */
@Component
public class BookingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BookingEventListener.class);
    private static final int REMEMBER = 1000;

    private final ObjectMapper mapper;

    // the last 1000 event ids (oldest removed first). Lost on restart: a real service would use a database.
    private final Map<String, Boolean> seen = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > REMEMBER;
        }
    };

    public BookingEventListener(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @KafkaListener(topics = "${notification.topic}")
    public void onMessage(ConsumerRecord<String, String> record) {
        // the request id of the booking travels in a Kafka header: put it in the log context
        MDC.put(RequestIdFilter.MDC_KEY, requestId(record));
        try {
            handle(record);
        } finally {
            MDC.remove(RequestIdFilter.MDC_KEY);
        }
    }

    private void handle(ConsumerRecord<String, String> record) {
        BookingEvent event;
        try {
            event = mapper.readValue(record.value(), BookingEvent.class);
        } catch (RuntimeException e) {
            // A message we cannot read ("poison message"): log it and go on, or it would block the topic.
            // KNOWN GAP: a real system sends it to a "dead letter topic" for a human to look at.
            log.warn("SKIPPED unreadable message partition={} offset={}: {}", record.partition(), record.offset(), e.toString());
            return;
        }
        if (event.eventId() == null || event.bookingId() == null) {
            log.warn("SKIPPED message without eventId or bookingId partition={} offset={}", record.partition(), record.offset());
            return;
        }
        if (isRepeat(event.eventId())) {
            log.info("SKIPPED repeated event {} (booking {})", event.eventId(), event.bookingId());
            return;
        }
        log.info("NOTIFICATION to {}: booking {} confirmed, {} x {} seat(s), amount {} (partition={} offset={})",
                event.customerId() == null ? "customer" : event.customerId(), event.bookingId(), event.movieTitle(), event.seats(), event.amount(), record.partition(), record.offset());
    }

    private synchronized boolean isRepeat(String eventId) {
        return seen.put(eventId, Boolean.TRUE) != null;
    }

    private static String requestId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(RequestIdFilter.HEADER);
        if (header == null) {
            return "none";
        }
        String value = new String(header.value(), StandardCharsets.UTF_8);
        // same safe rule as RequestIdFilter: a header could contain anything
        return value.matches("^[A-Za-z0-9-]{1,64}$") ? value : "none";
    }
}
