package com.example.cinema.ai.error;

import com.example.cinema.platform.ApiError;
import com.example.cinema.platform.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import java.time.Instant;

// Part 21: when the AI model (Ollama) cannot be reached, give a short, clear answer
// instead of a long crash message. The body is the shared ApiError JSON of all services.
// @Order: this handler must be asked BEFORE the shared catch-all handler (platform-starter),
// otherwise a dead Ollama would become a vague 500.
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AiExceptionHandler.class);

    // The model did not answer in time -> 504
    // Ollama is not running or not reachable -> 503
    // ResourceAccessException = normal calls. WebClientRequestException = the streaming call (/ai/stream).
    @ExceptionHandler({ResourceAccessException.class, WebClientRequestException.class})
    public ResponseEntity<ApiError> handleModelNotReachable(Exception e, HttpServletRequest request) {
        if (isTimeout(e)) {
            log.warn("The AI model did not answer in time: {}", e.getMessage());
            return build(HttpStatus.GATEWAY_TIMEOUT, "AI_MODEL_TIMEOUT",
                    "The AI model took too long to answer. Please try again.", request);
        }
        log.warn("The AI model is not reachable: {}", e.getMessage());
        return build(HttpStatus.SERVICE_UNAVAILABLE, "AI_MODEL_UNAVAILABLE",
                "The AI model is not available. Is Ollama running?", request);
    }

    private static ResponseEntity<ApiError> build(HttpStatus status, String code, String message,
                                                  HttpServletRequest request) {
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        return ResponseEntity.status(status).body(new ApiError(Instant.now(), status.value(), code, message,
                request == null ? null : request.getRequestURI(), requestId == null ? "none" : requestId));
    }

    // Look through the chain of causes: is one of them a timeout?
    // Different HTTP libraries use different timeout classes (SocketTimeoutException,
    // HttpTimeoutException, Netty's ReadTimeoutException...), but all have "TimeoutException" in the name.
    static boolean isTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getClass().getSimpleName().endsWith("TimeoutException")) {
                return true;
            }
        }
        return false;
    }
}
