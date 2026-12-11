package com.example.cinema.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Builds a signed JWT: who you are (sub), your roles, who made it (iss), when it ends (exp). */
@Service
public class TokenService {

    /** The other services accept only tokens with this issuer. */
    public static final String ISSUER = "cinema-auth";

    private final JwtEncoder encoder;
    private final Duration lifetime;
    private final Duration serviceLifetime;

    public TokenService(JwtEncoder encoder,
                        @Value("${security.jwt.ttl-minutes:15}") long ttlMinutes,
                        @Value("${security.jwt.service-ttl-minutes:5}") long serviceTtlMinutes) {
        this.encoder = encoder;
        this.lifetime = Duration.ofMinutes(ttlMinutes);
        this.serviceLifetime = Duration.ofMinutes(serviceTtlMinutes);
    }

    public LoginResponse create(Authentication authentication) {
        // Keep only the roles. Spring Security 7 also adds other authorities (for example FACTOR_PASSWORD =
        // "this user proved the password"): those are not roles and must not go in the token.
        // "ROLE_USER" -> "USER": the services add the ROLE_ prefix again when they read the token
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .toList();
        return sign(authentication.getName(), roles, lifetime);
    }

    /** A token for a SERVICE (not a person): role SERVICE and a shorter life. */
    public LoginResponse createForService(String clientId) {
        return sign(clientId, List.of("SERVICE"), serviceLifetime);
    }

    private LoginResponse sign(String subject, List<String> roles, Duration life) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plus(life))
                .claim("roles", roles)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new LoginResponse(token, "Bearer", life.toSeconds());
    }
}
