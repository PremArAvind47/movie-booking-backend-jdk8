package com.example.cinema.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceClientsTest {

    private final ServiceClients clients = new ServiceClients(new BCryptPasswordEncoder(), "right-secret");

    @Test
    void theRightClientAndSecretMatch() {
        assertTrue(clients.matches("booking-service", "right-secret"));
    }

    @Test
    void aWrongSecretIsRefused() {
        assertFalse(clients.matches("booking-service", "wrong"));
    }

    @Test
    void anUnknownClientIsRefusedEvenWithTheSameSecret() {
        assertFalse(clients.matches("movie-service", "right-secret"));
    }
}
