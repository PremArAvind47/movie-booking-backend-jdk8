package com.example.cinema.payment;

import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * INTERNAL APIs: the gateway does NOT route to them. Who may call what is in SecurityConfig:
 *   POST /payments, POST /payments/{id}/refund, GET /payments/{id}   a service token (role SERVICE) or ADMIN for the last two
 *   /ledger/**, /audit/**                                             ADMIN only
 */
@RestController
@RequestMapping("/api/v1")
public class PaymentController {

    private final PaymentService service;
    private final Ledger ledger;
    private final AuditTrail audit;

    public PaymentController(PaymentService service, Ledger ledger, AuditTrail audit) {
        this.service = service;
        this.ledger = ledger;
        this.audit = audit;
    }

    @PostMapping("/payments")
    public PaymentResult pay(@Valid @RequestBody PaymentRequest request, Authentication caller) {
        return service.pay(request, caller.getName());
    }

    @GetMapping("/payments/{id}")
    public PaymentDetails get(@PathVariable String id) {
        return service.get(id);
    }

    @PostMapping("/payments/{id}/refund")
    public PaymentResult refund(@PathVariable String id, Authentication caller) {
        return service.refund(id, caller.getName());
    }

    @GetMapping("/ledger/entries")
    public List<LedgerEntry> ledgerEntries() {
        return ledger.entries();
    }

    /** Balances per account, and a check that debits = credits. */
    @GetMapping("/ledger/balances")
    public Map<String, Object> balances() {
        return Map.of("balancesMinor", ledger.balances(), "balanced", ledger.isBalanced());
    }

    @GetMapping("/audit")
    public List<AuditEntry> auditEntries() {
        return audit.entries();
    }

    /** firstBrokenSeq 0 = the chain is intact. */
    @GetMapping("/audit/verify")
    public Map<String, Object> verifyAudit() {
        long broken = audit.firstBrokenSeq();
        return Map.of("intact", broken == 0, "firstBrokenSeq", broken);
    }
}
