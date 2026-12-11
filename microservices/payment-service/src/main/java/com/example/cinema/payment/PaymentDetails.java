package com.example.cinema.payment;

import java.util.List;

/** The full view of one payment, with its history (for GET /api/v1/payments/{id}). */
public record PaymentDetails(String paymentId, String paymentKey, String customerId, long amountMinor, String currency,
                             PaymentStatus status, String message, List<Payment.Step> history) {
}
