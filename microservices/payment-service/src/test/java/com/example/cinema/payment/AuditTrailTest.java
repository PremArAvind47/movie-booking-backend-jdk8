package com.example.cinema.payment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AuditTrailTest {

    private final AuditTrail audit = new AuditTrail(new MutableClock());

    @Test
    void anEmptyTrailIsIntact() {
        assertEquals(0, audit.firstBrokenSeq());
    }

    @Test
    void eachLineHoldsTheHashOfTheLineBefore() {
        audit.record("a", "X", "p1", "one", "r1");
        audit.record("a", "Y", "p1", "two", "r2");

        assertEquals(audit.entries().get(0).hash(), audit.entries().get(1).prevHash());
        assertNotEquals(audit.entries().get(0).hash(), audit.entries().get(1).hash());
    }

    @Test
    void aChangedLineIsFound() {
        audit.record("a", "X", "p1", "one", "r1");
        audit.record("a", "Y", "p1", "two", "r2");
        audit.record("a", "Z", "p1", "three", "r3");
        AuditEntry second = audit.entries().get(1);
        // somebody rewrites the detail of line 2 but keeps its old hash
        audit.replaceForTest(1, new AuditEntry(second.seq(), second.at(), second.actor(), second.action(),
                second.paymentId(), "tampered", second.requestId(), second.prevHash(), second.hash()));

        assertEquals(2, audit.firstBrokenSeq());
    }
}
