package com.example.cinema.booking.client;

/** Money is sent in the smallest unit (paise) with a currency. customerId = who pays. */
public record PaymentRequest(String paymentKey, String customerId, long amountMinor, String currency) {
}
