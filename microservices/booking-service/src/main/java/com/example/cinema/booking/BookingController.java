package com.example.cinema.booking;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * PUBLIC API (the gateway exposes it). Every call needs a login token (see SecurityConfig).
 * Who may call what: POST and GET by id = USER or ADMIN (a USER sees only their own booking),
 * GET list = ADMIN only.
 */
@RestController
@RequestMapping("/api/v1/bookings")
@SecurityRequirement(name = "bearerAuth")   // only for the Swagger page: shows the Authorize button
public class BookingController {

    private final BookingService service;

    public BookingController(BookingService service) {
        this.service = service;
    }

    // @AuthenticationPrincipal Jwt = the checked token of the caller. getSubject() = the username.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Booking create(@Valid @RequestBody CreateBookingRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.book(request, jwt.getSubject());
    }

    @GetMapping("/{id}")
    public Booking get(@PathVariable String id, @AuthenticationPrincipal Jwt jwt, Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        return service.get(id, jwt.getSubject(), admin);
    }

    @GetMapping
    public List<Booking> list() {
        return service.list();
    }
}
