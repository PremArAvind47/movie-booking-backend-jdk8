package com.example.cinema.booking.client;

import com.example.cinema.platform.ApiException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class DownstreamErrorDecoderTest {

    private final DownstreamErrorDecoder decoder = new DownstreamErrorDecoder(new ObjectMapper());

    private Response answer(int status, String body) {
        Request request = Request.create(Request.HttpMethod.POST, "http://payment-service/x", Collections.emptyMap(), null, StandardCharsets.UTF_8, null);
        return Response.builder().status(status).request(request).headers(Collections.emptyMap())
                .body(body, StandardCharsets.UTF_8).build();
    }

    @Test
    void a401FromAnotherServiceIsNotShownAsA401ToTheCustomer() {
        Exception e = decoder.decode("PaymentClient#pay", answer(401, "{}"));

        ApiException api = assertInstanceOf(ApiException.class, e);
        assertEquals(HttpStatus.BAD_GATEWAY, api.getStatus());
        assertEquals("INTERNAL_AUTH_FAILED", api.getCode());
    }

    @Test
    void a403IsTreatedTheSameWay() {
        ApiException api = assertInstanceOf(ApiException.class, decoder.decode("PaymentClient#pay", answer(403, "{}")));
        assertEquals("INTERNAL_AUTH_FAILED", api.getCode());
    }

    @Test
    void aBusinessErrorKeepsItsOwnCodeAndStatus() {
        String body = "{\"timestamp\":\"2026-12-11T10:00:00Z\",\"status\":409,\"code\":\"NOT_ENOUGH_SEATS\",\"message\":\"Only 1 left\",\"path\":\"/x\",\"requestId\":\"r\"}";

        ApiException api = assertInstanceOf(ApiException.class, decoder.decode("MovieClient#reserve", answer(409, body)));

        assertEquals(HttpStatus.CONFLICT, api.getStatus());
        assertEquals("NOT_ENOUGH_SEATS", api.getCode());
    }
}
