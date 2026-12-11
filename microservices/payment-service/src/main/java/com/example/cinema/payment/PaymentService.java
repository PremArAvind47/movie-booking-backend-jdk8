package com.example.cinema.payment;

import com.example.cinema.platform.ApiException;
import com.example.cinema.platform.RequestIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Pretend payment provider (no real money, no database, no real card network).
 * What makes it "bank style":
 *   - money is a whole number of paise + a currency, never a double
 *   - a state machine (CREATED, AUTHORIZED, CAPTURED, DECLINED, REFUNDED): illegal moves are refused
 *   - idempotency: the same paymentKey never charges twice; the same key with other data is refused
 *   - checks before the money moves: amount limit and "too many payments in a minute" per customer
 *   - a double-entry ledger and a tamper-evident audit trail for every step
 *   - no card data, and personal data is masked in the logs
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final Duration VELOCITY_WINDOW = Duration.ofMinutes(1);

    private final PaymentRules rules;
    private final Ledger ledger;
    private final AuditTrail audit;
    private final Clock clock;

    private final Map<String, Payment> byKey = new HashMap<>();
    private final Map<String, Payment> byId = new HashMap<>();
    private final Map<String, Deque<Instant>> recentByCustomer = new HashMap<>();

    public PaymentService(PaymentRules rules, Ledger ledger, AuditTrail audit, Clock clock) {
        this.rules = rules;
        this.ledger = ledger;
        this.audit = audit;
        this.clock = clock;
    }

    /** actor = who is calling (the name in the token, for example "booking-service"). */
    public synchronized PaymentResult pay(PaymentRequest request, String actor) {
        Payment existing = byKey.get(request.paymentKey());
        if (existing != null) {
            return repeat(existing, request, actor);
        }

        Instant now = clock.instant();
        Payment payment = new Payment(UUID.randomUUID().toString(), request.paymentKey(), request.customerId(),
                request.amountMinor(), request.currency());
        byKey.put(payment.key(), payment);
        byId.put(payment.id(), payment);
        audit.record(actor, "PAYMENT_CREATED", payment.id(),
                "key=" + payment.key() + " amount=" + money(payment.amountMinor(), payment.currency()), requestId());

        String declineReason = declineReason(payment, now);
        if (declineReason != null) {
            payment.moveTo(PaymentStatus.DECLINED, declineReason, now);
            audit.record(actor, "PAYMENT_DECLINED", payment.id(), declineReason, requestId());
        } else {
            payment.moveTo(PaymentStatus.AUTHORIZED, "Money reserved", now);
            audit.record(actor, "PAYMENT_AUTHORIZED", payment.id(), "", requestId());
            ledger.transfer("CUSTOMER:" + payment.customerId(), Ledger.MERCHANT, payment.amountMinor(), payment.currency(), payment.id());
            payment.moveTo(PaymentStatus.CAPTURED, "Paid", clock.instant());
            audit.record(actor, "PAYMENT_CAPTURED", payment.id(), "ledger updated", requestId());
        }
        log.info("Payment {} for customer {} -> {}", payment.key(), Mask.of(payment.customerId()), payment.status());
        return payment.result();
    }

    /** Gives the money back: CAPTURED -> REFUNDED, and an opposite ledger transaction. Repeating it is safe. */
    public synchronized PaymentResult refund(String paymentId, String actor) {
        Payment payment = find(paymentId);
        if (payment.status() == PaymentStatus.REFUNDED) {
            return payment.result();
        }
        payment.moveTo(PaymentStatus.REFUNDED, "Refunded", clock.instant());   // refuses everything except CAPTURED
        ledger.transfer(Ledger.MERCHANT, "CUSTOMER:" + payment.customerId(), payment.amountMinor(), payment.currency(), payment.id());
        audit.record(actor, "PAYMENT_REFUNDED", payment.id(), "ledger reversed", requestId());
        log.info("Payment {} refunded for customer {}", payment.key(), Mask.of(payment.customerId()));
        return payment.result();
    }

    public synchronized PaymentDetails get(String paymentId) {
        return find(paymentId).details();
    }

    private Payment find(String paymentId) {
        Payment payment = byId.get(paymentId);
        if (payment == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "No payment with id " + paymentId);
        }
        return payment;
    }

    /** Same key: the same request returns the first result; a DIFFERENT request with that key is refused. */
    private PaymentResult repeat(Payment existing, PaymentRequest request, String actor) {
        boolean same = existing.amountMinor() == request.amountMinor()
                && existing.currency().equals(request.currency())
                && existing.customerId().equals(request.customerId());
        if (!same) {
            audit.record(actor, "IDEMPOTENCY_KEY_REUSED", existing.id(), "same key, different data", requestId());
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                    "This payment key was already used for a different payment");
        }
        log.info("Payment {} was already processed, returning the first result", existing.key());
        return existing.result();
    }

    /** null = go on, otherwise the reason to decline. */
    private String declineReason(Payment payment, Instant now) {
        if (payment.amountMinor() > rules.maxAmountMinor()) {
            return "Amount is above the limit of " + money(rules.maxAmountMinor(), payment.currency());
        }
        Deque<Instant> recent = recentByCustomer.computeIfAbsent(payment.customerId(), k -> new ArrayDeque<>());
        while (!recent.isEmpty() && recent.peekFirst().isBefore(now.minus(VELOCITY_WINDOW))) {
            recent.removeFirst();
        }
        if (recent.size() >= rules.maxPaymentsPerMinute()) {
            return "Too many payments in one minute. Please wait a little";
        }
        recent.addLast(now);
        return null;
    }

    /** 100000 paise -> "1000.00 INR" (integer math only). */
    static String money(long minor, String currency) {
        return (minor / 100) + "." + String.format("%02d", minor % 100) + " " + currency;
    }

    private static String requestId() {
        return Objects.toString(MDC.get(RequestIdFilter.MDC_KEY), "none");
    }
}
