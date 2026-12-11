package com.example.cinema.booking.client;

public record PaymentResult(String paymentId, String paymentKey, long amountMinor, String currency, String status,
                            String message) {

    /** CAPTURED = the money was taken. Anything else is not a paid booking. */
    public boolean approved() {
        return "CAPTURED".equals(status);
    }
}
