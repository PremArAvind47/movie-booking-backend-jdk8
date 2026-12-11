package com.example.cinema.payment;

import com.example.cinema.platform.ApiError;
import com.example.cinema.platform.RequestIdFilter;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * payment-service is the most sensitive service, so nobody gets in without a valid token.
 * Two kinds of tokens work here (both made by auth-service):
 *   - a SERVICE token: booking-service asks auth-service for it with its own client id + secret
 *   - an ADMIN token (a person): may look at payments, the ledger and the audit trail
 * A normal USER token is refused (403).
 * Spring Security also adds safe response headers by itself (Cache-Control: no-store, X-Content-Type-Options, X-Frame-Options).
 */
@Configuration
@OpenAPIDefinition(info = @Info(title = "payment-service"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {

    /** Same value as auth-service's TokenService.ISSUER. Services do not share code, so it is written twice. */
    static final String ISSUER = "cinema-auth";

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, ObjectMapper mapper) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)                 // no cookies, no session: only a token
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus",
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // the other actuator pages (refresh) change settings: ADMIN only
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments").hasRole("SERVICE")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/*").hasAnyRole("SERVICE", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/*/refund").hasAnyRole("SERVICE", "ADMIN")
                        .requestMatchers("/api/v1/ledger/**", "/api/v1/audit/**").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(roleConverter()))
                        .authenticationEntryPoint((req, res, e) -> write(mapper, req, res, HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED", "A valid token is needed: Authorization: Bearer <token>"))
                        .accessDeniedHandler((req, res, e) -> write(mapper, req, res, HttpStatus.FORBIDDEN,
                                "FORBIDDEN", "Your role is not allowed to do this")))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> write(mapper, req, res, HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED", "A valid token is needed: Authorization: Bearer <token>"))
                        .accessDeniedHandler((req, res, ex) -> write(mapper, req, res, HttpStatus.FORBIDDEN,
                                "FORBIDDEN", "Your role is not allowed to do this")));
        return http.build();
    }

    /** The token has  "roles": ["SERVICE"]  ->  Spring authority  ROLE_SERVICE  (what hasRole("SERVICE") checks). */
    private static JwtAuthenticationConverter roleConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /** Checks the signature (same secret as auth-service), the expiry time and the issuer. */
    @Bean
    JwtDecoder jwtDecoder(@Value("${security.jwt.secret}") String secret) {
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        return decoder;
    }

    /** The error body is the same JSON as everywhere else (ApiError). */
    private static void write(ObjectMapper mapper, HttpServletRequest request, HttpServletResponse response,
                              HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        response.getWriter().write(mapper.writeValueAsString(new ApiError(Instant.now(), status.value(), code, message,
                request.getRequestURI(), requestId == null ? "none" : requestId)));
    }
}
