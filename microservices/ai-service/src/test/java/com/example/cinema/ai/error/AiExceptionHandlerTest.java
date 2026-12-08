package com.example.cinema.ai.error;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Fast tests for the error answers. They do not need Ollama.
class AiExceptionHandlerTest {

    private final AiExceptionHandler handler = new AiExceptionHandler();

    @Test
    void connectionRefusedGives503() {
        var response = handler.handleModelNotReachable(
                new ResourceAccessException("I/O error", new ConnectException("Connection refused")), null);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertTrue(response.getBody().message().contains("Ollama"));
        assertEquals("AI_MODEL_UNAVAILABLE", response.getBody().code());
    }

    @Test
    void streamingConnectionRefusedGives503() {
        var request = new org.springframework.web.reactive.function.client.WebClientRequestException(
                new ConnectException("Connection refused"), org.springframework.http.HttpMethod.POST,
                java.net.URI.create("http://localhost:11434/api/chat"), org.springframework.http.HttpHeaders.EMPTY);
        var response = handler.handleModelNotReachable(request, null);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    }

    @Test
    void socketTimeoutGives504() {
        var response = handler.handleModelNotReachable(
                new ResourceAccessException("I/O error", new SocketTimeoutException("Read timed out")), null);
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
        assertEquals("AI_MODEL_TIMEOUT", response.getBody().code());
    }

    @Test
    void httpTimeoutGives504() {
        var response = handler.handleModelNotReachable(
                new ResourceAccessException("I/O error", new HttpTimeoutException("request timed out")), null);
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
    }

    @Test
    void nettyStyleReadTimeoutGives504() {
        // the real one is io.netty.handler.timeout.ReadTimeoutException; same name ending
        class ReadTimeoutException extends IOException { }
        var response = handler.handleModelNotReachable(
                new ResourceAccessException("I/O error", new IOException(new ReadTimeoutException())), null);
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
    }

    @Test
    void timeoutHiddenDeeperInTheCausesIsStillFound() {
        var deep = new IOException("wrapper", new SocketTimeoutException("Read timed out"));
        var response = handler.handleModelNotReachable(new ResourceAccessException("I/O error", deep), null);
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
    }
}
