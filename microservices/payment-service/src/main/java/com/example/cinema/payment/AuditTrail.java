package com.example.cinema.payment;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * An append-only record of what happened, with a hash chain: each line contains the hash of the line before it.
 * If somebody changes or removes an old line, the hashes after it no longer fit and verify() finds it.
 * (This is "tamper-evident", not "tamper-proof": it is in memory here. A real system writes it to a
 * write-once store and signs it.)
 */
@Component
public class AuditTrail {

    private static final String START = "0".repeat(64);

    private final Clock clock;
    private final List<AuditEntry> entries = new ArrayList<>();

    public AuditTrail(Clock clock) {
        this.clock = clock;
    }

    public synchronized void record(String actor, String action, String paymentId, String detail, String requestId) {
        String prev = entries.isEmpty() ? START : entries.get(entries.size() - 1).hash();
        long seq = entries.size() + 1L;
        var at = clock.instant();
        String hash = hash(prev, seq, at.toString(), actor, action, paymentId, detail, requestId);
        entries.add(new AuditEntry(seq, at, actor, action, paymentId, detail, requestId, prev, hash));
    }

    public synchronized List<AuditEntry> entries() {
        return List.copyOf(entries);
    }

    /** 0 = the chain is fine, otherwise the number (seq) of the first line that does not fit. */
    public synchronized long firstBrokenSeq() {
        String prev = START;
        for (AuditEntry e : entries) {
            String expected = hash(prev, e.seq(), e.at().toString(), e.actor(), e.action(), e.paymentId(), e.detail(), e.requestId());
            if (!e.prevHash().equals(prev) || !e.hash().equals(expected)) {
                return e.seq();
            }
            prev = e.hash();
        }
        return 0;
    }

    /** Used only by the test to prove that a changed line is found. */
    synchronized void replaceForTest(int index, AuditEntry changed) {
        entries.set(index, changed);
    }

    private static String hash(Object... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder text = new StringBuilder();
            for (Object part : parts) {
                // a separator that cannot be inside a value, so "ab"+"c" and "a"+"bc" give different hashes
                text.append(part).append('\u001f');
            }
            return HexFormat.of().formatHex(digest.digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
