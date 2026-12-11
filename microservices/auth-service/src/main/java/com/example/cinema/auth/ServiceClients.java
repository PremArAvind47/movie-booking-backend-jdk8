package com.example.cinema.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * The services that may ask for a SERVICE token (client id + client secret, like a username + password for a program).
 * Only the BCrypt hash of each secret is kept in memory. DEMO: one client. A real system keeps them in a vault.
 */
@Component
public class ServiceClients {

    private final PasswordEncoder encoder;
    private final Map<String, String> hashes;
    private final String unknownClientHash;

    public ServiceClients(PasswordEncoder encoder,
                          @Value("${security.service-clients.booking-service.secret}") String bookingServiceSecret) {
        this.encoder = encoder;
        this.hashes = Map.of("booking-service", encoder.encode(bookingServiceSecret));
        this.unknownClientHash = encoder.encode("not-a-real-secret");
    }

    public boolean matches(String clientId, String secret) {
        String hash = hashes.get(clientId);
        // an unknown client does the same amount of work, so the answer time does not tell which part was wrong
        boolean secretMatches = encoder.matches(secret, hash != null ? hash : unknownClientHash);
        return hash != null && secretMatches;
    }
}
