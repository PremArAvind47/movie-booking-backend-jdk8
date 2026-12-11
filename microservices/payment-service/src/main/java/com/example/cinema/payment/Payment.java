package com.example.cinema.payment;

import com.example.cinema.platform.ApiException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** One payment and its history. The status can only change through moveTo(), which follows the state machine. */
class Payment {

    /** One step of the history. */
    record Step(PaymentStatus from, PaymentStatus to, String message, Instant at) {
    }

    private final String id;
    private final String key;
    private final String customerId;
    private final long amountMinor;
    private final String currency;
    private PaymentStatus status = PaymentStatus.CREATED;
    private String message = "Created";
    private final List<Step> history = new ArrayList<>();

    Payment(String id, String key, String customerId, long amountMinor, String currency) {
        this.id = id;
        this.key = key;
        this.customerId = customerId;
        this.amountMinor = amountMinor;
        this.currency = currency;
    }

    void moveTo(PaymentStatus next, String why, Instant now) {
        if (!status.canMoveTo(next)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_PAYMENT_STATE",
                    "A payment that is " + status + " cannot become " + next);
        }
        history.add(new Step(status, next, why, now));
        status = next;
        message = why;
    }

    String id() { return id; }
    String key() { return key; }
    String customerId() { return customerId; }
    long amountMinor() { return amountMinor; }
    String currency() { return currency; }
    PaymentStatus status() { return status; }

    PaymentResult result() {
        return new PaymentResult(id, key, amountMinor, currency, status, message);
    }

    PaymentDetails details() {
        return new PaymentDetails(id, key, customerId, amountMinor, currency, status, message, List.copyOf(history));
    }
}
