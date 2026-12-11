package com.example.cinema.payment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerTest {

    private final Ledger ledger = new Ledger(new MutableClock());

    @Test
    void oneTransferMakesOneDebitAndOneCreditWithTheSameTransactionId() {
        String txn = ledger.transfer("A", "B", 700, "INR", "p1");

        assertEquals(2, ledger.entries().size());
        assertEquals(LedgerEntry.Side.DEBIT, ledger.entries().get(0).side());
        assertEquals(LedgerEntry.Side.CREDIT, ledger.entries().get(1).side());
        assertEquals(txn, ledger.entries().get(0).transactionId());
        assertEquals(txn, ledger.entries().get(1).transactionId());
    }

    @Test
    void allBalancesTogetherAreAlwaysZero() {
        ledger.transfer("A", "B", 700, "INR", "p1");
        ledger.transfer("B", "C", 200, "INR", "p2");

        long sum = ledger.balances().values().stream().mapToLong(Long::longValue).sum();
        assertEquals(0, sum);
        assertTrue(ledger.isBalanced());
    }

    @Test
    void anAmountMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> ledger.transfer("A", "B", 0, "INR", "p1"));
    }
}
