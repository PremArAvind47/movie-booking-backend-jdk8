package com.example.cinema.booking.client;

import com.example.cinema.platform.ApiException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServiceTokenProviderTest {

    private final AtomicInteger logins = new AtomicInteger();
    private Instant now = Instant.parse("2026-12-11T10:00:00Z");
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    };

    private ServiceTokenProvider provider() {
        // every login gives a new token that lives 300 seconds
        return new ServiceTokenProvider(() -> new ServiceTokenProvider.TokenResponse("t" + logins.incrementAndGet(), "Bearer", 300), clock);
    }

    @Test
    void theTokenIsReusedWhileItIsValid() {
        ServiceTokenProvider provider = provider();

        assertEquals("Bearer t1", provider.bearer());
        now = now.plus(Duration.ofSeconds(200));
        assertEquals("Bearer t1", provider.bearer());
        assertEquals(1, logins.get());
    }

    @Test
    void aNewTokenIsFetchedShortlyBeforeTheOldOneEnds() {
        ServiceTokenProvider provider = provider();
        provider.bearer();

        now = now.plus(Duration.ofSeconds(275));     // 25 s left: inside the 30 s safety margin

        assertEquals("Bearer t2", provider.bearer());
    }

    @Test
    void ifTheLoginFailsTheAnswerIsA503() {
        ServiceTokenProvider provider = new ServiceTokenProvider(() -> { throw new RuntimeException("connection refused"); }, clock);

        ApiException e = assertThrows(ApiException.class, provider::bearer);

        assertEquals("AUTH_SERVICE_UNAVAILABLE", e.getCode());
    }
}
