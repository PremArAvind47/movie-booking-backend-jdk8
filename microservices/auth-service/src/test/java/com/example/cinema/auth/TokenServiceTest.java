package com.example.cinema.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Makes a token with the real TokenService and checks it with a decoder built like the other services build theirs. */
class TokenServiceTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123456";

    private TokenService tokenService(String secret, long ttlMinutes) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), ttlMinutes, 5);
    }

    private NimbusJwtDecoder decoder(String secret) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(TokenService.ISSUER));
        return decoder;
    }

    private UsernamePasswordAuthenticationToken ann() {
        return UsernamePasswordAuthenticationToken.authenticated("ann", null, AuthorityUtils.createAuthorityList("ROLE_USER"));
    }

    @Test
    void tokenHasTheUserAndTheRoleWithoutThePrefix() {
        LoginResponse response = tokenService(SECRET, 15).create(ann());

        Jwt jwt = decoder(SECRET).decode(response.token());

        assertEquals("ann", jwt.getSubject());
        assertEquals(java.util.List.of("USER"), jwt.getClaimAsStringList("roles"));
        assertEquals("Bearer", response.tokenType());
        assertEquals(900, response.expiresInSeconds());
    }

    @Test
    void onlyRolesGoInTheToken() {
        var auth = UsernamePasswordAuthenticationToken.authenticated("ann", null,
                AuthorityUtils.createAuthorityList("ROLE_USER", "FACTOR_PASSWORD"));

        Jwt jwt = decoder(SECRET).decode(tokenService(SECRET, 15).create(auth).token());

        assertEquals(java.util.List.of("USER"), jwt.getClaimAsStringList("roles"));
    }

    @Test
    void aTokenSignedWithAnotherSecretIsRefused() {
        String token = tokenService("another-secret-another-secret-another-1234", 15).create(ann()).token();

        assertThrows(JwtException.class, () -> decoder(SECRET).decode(token));
    }

    @Test
    void anExpiredTokenIsRefused() {
        // a token made by hand that ended 1 hour ago (the decoder allows 60 s of clock difference)
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        var now = java.time.Instant.now();
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
                .issuer(TokenService.ISSUER).subject("ann")
                .issuedAt(now.minusSeconds(7200)).expiresAt(now.minusSeconds(3600)).build();
        String token = encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        JwtException e = assertThrows(JwtException.class, () -> decoder(SECRET).decode(token));
        assertTrue(e.getMessage().toLowerCase().contains("expired"), e.getMessage());
    }

    @Test
    void aServiceTokenHasTheRoleServiceAndAShortLife() {
        LoginResponse response = tokenService(SECRET, 15).createForService("booking-service");

        Jwt jwt = decoder(SECRET).decode(response.token());

        assertEquals("booking-service", jwt.getSubject());
        assertEquals(java.util.List.of("SERVICE"), jwt.getClaimAsStringList("roles"));
        assertEquals(300, response.expiresInSeconds());       // 5 minutes
    }
}
