package com.example.cinema.auth;

import com.example.cinema.platform.ApiException;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * INTERNAL API: a service (not a person) trades its client id + secret for a short SERVICE token.
 * The gateway has NO route to /internal/**, so it cannot be reached from outside.
 */
@RestController
@RequestMapping("/internal/v1")
public class ServiceTokenController {

    private static final Logger log = LoggerFactory.getLogger(ServiceTokenController.class);

    private final ServiceClients clients;
    private final TokenService tokens;

    public ServiceTokenController(ServiceClients clients, TokenService tokens) {
        this.clients = clients;
        this.tokens = tokens;
    }

    @PostMapping("/service-token")
    public LoginResponse serviceToken(@Valid @RequestBody ServiceTokenRequest request) {
        if (!clients.matches(request.clientId(), request.clientSecret())) {
            log.warn("SERVICE TOKEN refused for client '{}'", request.clientId().replaceAll("[^A-Za-z0-9._-]", "?"));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Wrong client id or secret");
        }
        log.info("SERVICE TOKEN issued to {}", request.clientId());
        return tokens.createForService(request.clientId());
    }
}
