package com.example.cinema.payment;

/** What the caller gets back. amountMinor is in paise. */
public record PaymentResult(String paymentId, String paymentKey, long amountMinor, String currency,
                            PaymentStatus status, String message) {
}
