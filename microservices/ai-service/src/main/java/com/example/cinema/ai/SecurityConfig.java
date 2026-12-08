package com.example.cinema.ai;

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
 * ai-service checks the login token ITSELF, even though the gateway checked it already (same idea as booking-service).
 * Every AI call costs time (and, with a cloud model, money), so nobody gets in without a login.
 *
 *   GET /api/v1/ai/evaluate      ADMIN only (the quiz makes about 10 model calls and takes minutes)
 *   /api/v1/ai/**                USER or ADMIN
 *
 * The role is also passed to the tools (AiController.roleOf): only an ADMIN may read customer details.
 */
@Configuration
@OpenAPIDefinition(info = @Info(title = "ai-service"))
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
                        .requestMatchers("/actuator/**", "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/ai/evaluate").hasRole("ADMIN")
                        .requestMatchers("/api/v1/ai/**").hasAnyRole("USER", "ADMIN")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(roleConverter()))
                        .authenticationEntryPoint((req, res, e) -> write(mapper, req, res, HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED", "Login first and send the header  Authorization: Bearer <token>"))
                        .accessDeniedHandler((req, res, e) -> write(mapper, req, res, HttpStatus.FORBIDDEN,
                                "FORBIDDEN", "Your role is not allowed to do this")))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> write(mapper, req, res, HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED", "Login first and send the header  Authorization: Bearer <token>"))
                        .accessDeniedHandler((req, res, ex) -> write(mapper, req, res, HttpStatus.FORBIDDEN,
                                "FORBIDDEN", "Your role is not allowed to do this")));
        return http.build();
    }

    /** The token has  "roles": ["USER"]  ->  Spring authority  ROLE_USER  (what hasRole("USER") checks). */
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
