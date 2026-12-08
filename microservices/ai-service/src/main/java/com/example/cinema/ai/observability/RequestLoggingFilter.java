package com.example.cinema.ai.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

// Part 16: runs around EVERY request and logs one summary line when it is finished:
// method, path, status and how long it took.
// The request id is NOT made here any more: the shared RequestIdFilter (platform-starter) reads it from the
// gateway header X-Request-Id and puts it in the log context (MDC). This filter runs after it (default order),
// so its log line carries the same id.
@Component
public class RequestLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);                // the real work happens here
        } finally {
            log.info("REQUEST {} {} -> {} in {} ms",
                    request.getMethod(), request.getRequestURI(), response.getStatus(),
                    System.currentTimeMillis() - start);
        }
    }
}
