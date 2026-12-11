package com.example.cinema.payment;

import com.example.cinema.platform.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentServiceTest {

    private MutableClock clock;
    private Ledger ledger;
    private AuditTrail audit;
    private PaymentService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        ledger = new Ledger(clock);
        audit = new AuditTrail(clock);
        // limit 1000.00 INR (= 100000 paise), at most 3 new payments per customer per minute
        service = new PaymentService(new PaymentRules(100_000, 3), ledger, audit, clock);
    }

    private static PaymentRequest req(String key, String customer, long minor) {
        return new PaymentRequest(key, customer, minor, "INR");
    }

    @Test
    void smallAmountIsCaptured() {
        assertEquals(PaymentStatus.CAPTURED, service.pay(req("b1", "ann", 50_000), "booking-service").status());
    }

    @Test
    void amountAtTheLimitIsCapturedAndAboveIsDeclined() {
        assertEquals(PaymentStatus.CAPTURED, service.pay(req("b1", "ann", 100_000), "s").status());
        PaymentResult declined = service.pay(req("b2", "ann", 100_001), "s");
        assertEquals(PaymentStatus.DECLINED, declined.status());
        assertTrue(declined.message().contains("1000.00 INR"));
    }

    @Test
    void sameKeyAndSameDataReturnsTheFirstResultAndMovesMoneyOnce() {
        PaymentResult first = service.pay(req("b1", "ann", 50_000), "s");
        PaymentResult second = service.pay(req("b1", "ann", 50_000), "s");

        assertEquals(first.paymentId(), second.paymentId());
        assertEquals(2, ledger.entries().size());            // one transaction = two lines, not four
    }

    @Test
    void sameKeyWithDifferentDataIsRefused() {
        service.pay(req("b1", "ann", 50_000), "s");

        ApiException e = assertThrows(ApiException.class, () -> service.pay(req("b1", "ann", 90_000), "s"));

        assertEquals("IDEMPOTENCY_KEY_REUSED", e.getCode());
        assertEquals(2, ledger.entries().size());
    }

    @Test
    void aCapturedPaymentWritesBalancedLedgerLines() {
        service.pay(req("b1", "ann", 40_000), "s");

        assertEquals(-40_000L, ledger.balances().get("CUSTOMER:ann"));
        assertEquals(40_000L, ledger.balances().get(Ledger.MERCHANT));
        assertTrue(ledger.isBalanced());
    }

    @Test
    void aDeclinedPaymentMovesNoMoney() {
        service.pay(req("b1", "ann", 500_000), "s");

        assertTrue(ledger.entries().isEmpty());
    }

    @Test
    void tooManyPaymentsInOneMinuteAreDeclinedThenAllowedAgain() {
        service.pay(req("b1", "ann", 100), "s");
        service.pay(req("b2", "ann", 100), "s");
        service.pay(req("b3", "ann", 100), "s");

        PaymentResult fourth = service.pay(req("b4", "ann", 100), "s");
        assertEquals(PaymentStatus.DECLINED, fourth.status());
        assertTrue(fourth.message().startsWith("Too many payments"));
        // another customer is not affected
        assertEquals(PaymentStatus.CAPTURED, service.pay(req("b5", "bob", 100), "s").status());

        clock.advance(Duration.ofSeconds(61));
        assertEquals(PaymentStatus.CAPTURED, service.pay(req("b6", "ann", 100), "s").status());
    }

    @Test
    void refundReturnsTheMoneyAndIsSafeToRepeat() {
        PaymentResult paid = service.pay(req("b1", "ann", 40_000), "s");

        PaymentResult refunded = service.refund(paid.paymentId(), "s");
        service.refund(paid.paymentId(), "s");                 // again: nothing more happens

        assertEquals(PaymentStatus.REFUNDED, refunded.status());
        assertEquals(0L, ledger.balances().get("CUSTOMER:ann"));
        assertEquals(0L, ledger.balances().get(Ledger.MERCHANT));
        assertEquals(4, ledger.entries().size());
        assertTrue(ledger.isBalanced());
    }

    @Test
    void aDeclinedPaymentCannotBeRefunded() {
        PaymentResult declined = service.pay(req("b1", "ann", 500_000), "s");

        ApiException e = assertThrows(ApiException.class, () -> service.refund(declined.paymentId(), "s"));

        assertEquals("INVALID_PAYMENT_STATE", e.getCode());
    }

    @Test
    void unknownPaymentIsNotFound() {
        ApiException e = assertThrows(ApiException.class, () -> service.refund("nope", "s"));
        assertEquals("PAYMENT_NOT_FOUND", e.getCode());
    }

    @Test
    void theHistoryShowsEveryStep() {
        PaymentResult paid = service.pay(req("b1", "ann", 40_000), "s");

        PaymentDetails details = service.get(paid.paymentId());

        assertEquals(2, details.history().size());           // CREATED->AUTHORIZED, AUTHORIZED->CAPTURED
    }

    @Test
    void everyStepIsInTheAuditTrailAndTheChainIsIntact() {
        PaymentResult paid = service.pay(req("b1", "ann", 40_000), "booking-service");
        service.refund(paid.paymentId(), "admin");

        // created, authorized, captured, refunded
        assertEquals(4, audit.entries().size());
        assertEquals("booking-service", audit.entries().get(0).actor());
        assertEquals("admin", audit.entries().get(3).actor());
        assertEquals(0, audit.firstBrokenSeq());
    }

    @Test
    void theStateMachineRefusesIllegalMoves() {
        assertTrue(PaymentStatus.CREATED.canMoveTo(PaymentStatus.AUTHORIZED));
        assertTrue(PaymentStatus.CAPTURED.canMoveTo(PaymentStatus.REFUNDED));
        assertEquals(false, PaymentStatus.CREATED.canMoveTo(PaymentStatus.CAPTURED));
        assertEquals(false, PaymentStatus.DECLINED.canMoveTo(PaymentStatus.CAPTURED));
        assertEquals(false, PaymentStatus.REFUNDED.canMoveTo(PaymentStatus.CAPTURED));
    }
}
