package com.example.cinema.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * paymentKey = the booking id. Sending the same key again never charges twice.
 * Money is a whole number of the SMALLEST unit (paise: 100 paise = 1 rupee) plus a currency.
 * There is NO card field on purpose: this service never sees or stores a card number
 * (a request with an unknown field such as "cardNumber" is rejected, see fail-on-unknown-properties).
 */
public record PaymentRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]*") String paymentKey,
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9._-]*") String customerId,
        @NotNull @Positive Long amountMinor,
        @NotBlank @Pattern(regexp = "INR", message = "only INR is supported") String currency) {
}
