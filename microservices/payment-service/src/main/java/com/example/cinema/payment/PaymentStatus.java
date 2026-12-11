package com.example.cinema.payment;

import java.util.Set;

/**
 * The life of a payment (a small state machine). A payment may only move along these arrows:
 *
 *   CREATED --> AUTHORIZED --> CAPTURED --> REFUNDED
 *      |            |
 *      +--> DECLINED <--+        (DECLINED and REFUNDED are the end: nothing moves after them)
 *
 * AUTHORIZED = "the money is reserved", CAPTURED = "the money is taken".
 */
public enum PaymentStatus {
    CREATED, AUTHORIZED, CAPTURED, DECLINED, REFUNDED;

    public boolean canMoveTo(PaymentStatus next) {
        return allowedNext().contains(next);
    }

    private Set<PaymentStatus> allowedNext() {
        return switch (this) {
            case CREATED -> Set.of(AUTHORIZED, DECLINED);
            case AUTHORIZED -> Set.of(CAPTURED, DECLINED);
            case CAPTURED -> Set.of(REFUNDED);
            case DECLINED, REFUNDED -> Set.of();
        };
    }
}
