package com.example.cinema.gateway;

import com.example.cinema.platform.ApiError;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * The FRONT DOOR check. Rule: "who are you?" (authentication) is asked here; "what may you do?" (roles)
 * is decided by the service itself. The gateway only checks that the token is real, not changed and not expired.
 *
 *   POST /api/v1/auth/login        open (you have no token yet)
 *   /actuator/**, Swagger pages    open (demo)
 *   /api/v1/bookings/**            needs a valid token
 *   /api/v1/ai/**                  needs a valid token (every AI call is slow and costs something)
 *   everything else                open here (movies are public; paths without a route give 404)
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    /** Same value as auth-service's TokenService.ISSUER. Services do not share code, so it is written twice. */
    static final String ISSUER = "cinema-auth";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, ReactiveJwtDecoder decoder,
                                                  ObjectMapper mapper) {
        ServerAuthenticationEntryPoint unauthorized = (exchange, e) -> write(mapper, exchange, HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED", "Login first and send the header  Authorization: Bearer <token>");
        ServerAccessDeniedHandler forbidden = (exchange, e) -> write(mapper, exchange, HttpStatus.FORBIDDEN,
                "FORBIDDEN", "You are not allowed to do this");

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)          // no cookies, no session: only a token
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .authorizeExchange(a -> a
                        .pathMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .pathMatchers("/actuator/**", "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                                "/webjars/**").permitAll()
                        .pathMatchers("/api/v1/bookings/**", "/api/v1/ai/**").authenticated()
                        .anyExchange().permitAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtDecoder(decoder)).authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .build();
    }

    /** Checks the signature (same secret as auth-service), the expiry time and the issuer. */
    @Bean
    ReactiveJwtDecoder jwtDecoder(@Value("${security.jwt.secret}") String secret) {
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        return decoder;
    }

    /** The error body is the same JSON as everywhere else (ApiError). */
    private static Mono<Void> write(ObjectMapper mapper, ServerWebExchange exchange, HttpStatus status,
                                    String code, String message) {
        // the security check runs BEFORE the request id filter, so make an id here
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        String path = exchange.getRequest().getURI().getPath();
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set(RequestIdGlobalFilter.HEADER, requestId);
        ApiError body = new ApiError(Instant.now(), status.value(), code, message, path, requestId);
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(mapper.writeValueAsBytes(body));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }
}
