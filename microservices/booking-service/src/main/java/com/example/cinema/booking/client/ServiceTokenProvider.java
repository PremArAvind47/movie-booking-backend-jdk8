package com.example.cinema.booking.client;

import com.example.cinema.platform.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * booking-service is a SERVICE, not a person, so it has its own login: it sends its client id + secret to
 * auth-service and gets a short SERVICE token. payment-service accepts only that token (role SERVICE).
 * The token is kept and used again until 30 seconds before it ends (no login for every payment).
 */
@Component
public class ServiceTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(ServiceTokenProvider.class);
    private static final Duration SAFETY = Duration.ofSeconds(30);

    /** The answer of auth-service (same shape as its LoginResponse). */
    record TokenResponse(String token, String tokenType, long expiresInSeconds) {
    }

    private final Supplier<TokenResponse> fetcher;
    private final Clock clock;
    private String token;
    private Instant validUntil = Instant.EPOCH;

    @Autowired
    public ServiceTokenProvider(LoadBalancerClient loadBalancer,
                                @Value("${service-auth.client-id:booking-service}") String clientId,
                                @Value("${service-auth.client-secret}") String clientSecret) {
        // A plain RestClient that gives up fast. (It must NOT be a shared @LoadBalanced RestClient.Builder bean:
        // the Eureka client also uses that bean and then could not reach Eureka. Found by running it.)
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        RestClient client = RestClient.builder().requestFactory(factory).build();
        this.fetcher = () -> {
            // "auth-service" is looked up in the list from Eureka, like the Feign clients do
            ServiceInstance auth = loadBalancer.choose("auth-service");
            if (auth == null) {
                throw new IllegalStateException("auth-service is not in Eureka");
            }
            return client.post().uri(auth.getUri() + "/internal/v1/service-token")
                    .body(new TokenRequest(clientId, clientSecret))
                    .retrieve().body(TokenResponse.class);
        };
        this.clock = Clock.systemUTC();
    }

    /** For tests: the login call and the clock are given from outside. */
    ServiceTokenProvider(Supplier<TokenResponse> fetcher, Clock clock) {
        this.fetcher = fetcher;
        this.clock = clock;
    }

    private record TokenRequest(String clientId, String clientSecret) {
    }

    /** The value for the header:  Authorization: Bearer <token> */
    public synchronized String bearer() {
        Instant now = clock.instant();
        if (token == null || now.isAfter(validUntil.minus(SAFETY))) {
            try {
                TokenResponse response = fetcher.get();
                this.token = response.token();
                this.validUntil = now.plusSeconds(response.expiresInSeconds());
                log.info("Got a new service token (valid for {} s)", response.expiresInSeconds());
            } catch (RuntimeException e) {
                log.error("Could not get a service token: {}", e.toString());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_SERVICE_UNAVAILABLE",
                        "The login service is not available right now. Please try again in a moment.");
            }
        }
        return "Bearer " + token;
    }
}
