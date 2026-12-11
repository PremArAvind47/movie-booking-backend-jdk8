package com.example.cinema.payment;

import java.time.Instant;

/** One line of the audit trail: who did what, when. "hash" ties it to the line before it. */
public record AuditEntry(long seq, Instant at, String actor, String action, String paymentId, String detail,
                         String requestId, String prevHash, String hash) {
}
