package com.example.cinema.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * Settings that come from the Config Server (config-repo/payment-service.properties).
 * @RefreshScope means: after POST /actuator/refresh the new value is used WITHOUT a restart.
 */
@Component
@RefreshScope
public class PaymentRules {

    private final long maxAmountMinor;
    private final int maxPaymentsPerMinute;

    public PaymentRules(@Value("${payment.max-amount-minor:100000}") long maxAmountMinor,
                        @Value("${payment.max-payments-per-minute:10}") int maxPaymentsPerMinute) {
        this.maxAmountMinor = maxAmountMinor;
        this.maxPaymentsPerMinute = maxPaymentsPerMinute;
    }

    /** One payment above this amount (in paise) is declined. */
    public long maxAmountMinor() {
        return maxAmountMinor;
    }

    /** One customer may start at most this many new payments in one minute (a simple fraud check). */
    public int maxPaymentsPerMinute() {
        return maxPaymentsPerMinute;
    }
}
