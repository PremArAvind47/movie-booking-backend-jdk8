package com.example.cinema.payment;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * DOUBLE-ENTRY ledger (in memory). Every money movement is ONE transaction with TWO lines:
 * the same amount is taken from one account (DEBIT) and put in another (CREDIT).
 * So the sum of all debits always equals the sum of all credits; if not, something is wrong.
 * Lines are only added, never changed (to fix a mistake you post a new, opposite transaction: that is what a refund is).
 */
@Component
public class Ledger {

    public static final String MERCHANT = "MERCHANT:cinema";

    private final Clock clock;
    private final List<LedgerEntry> entries = new ArrayList<>();

    public Ledger(Clock clock) {
        this.clock = clock;
    }

    /** from = the account that pays (debit), to = the account that receives (credit). */
    public synchronized String transfer(String from, String to, long amountMinor, String currency, String paymentId) {
        if (amountMinor <= 0) {
            throw new IllegalArgumentException("A ledger amount must be positive");
        }
        String txn = UUID.randomUUID().toString();
        entries.add(new LedgerEntry(entries.size() + 1L, txn, from, LedgerEntry.Side.DEBIT, amountMinor, currency, paymentId, clock.instant()));
        entries.add(new LedgerEntry(entries.size() + 1L, txn, to, LedgerEntry.Side.CREDIT, amountMinor, currency, paymentId, clock.instant()));
        return txn;
    }

    public synchronized List<LedgerEntry> entries() {
        return List.copyOf(entries);
    }

    /** Balance of every account = credits - debits. All balances together are always 0. */
    public synchronized Map<String, Long> balances() {
        Map<String, Long> result = new TreeMap<>();
        for (LedgerEntry e : entries) {
            long signed = e.side() == LedgerEntry.Side.CREDIT ? e.amountMinor() : -e.amountMinor();
            result.merge(e.account(), signed, Long::sum);
        }
        return result;
    }

    /** true when total debits = total credits. */
    public synchronized boolean isBalanced() {
        long debit = 0;
        long credit = 0;
        for (LedgerEntry e : entries) {
            if (e.side() == LedgerEntry.Side.DEBIT) {
                debit += e.amountMinor();
            } else {
                credit += e.amountMinor();
            }
        }
        return debit == credit;
    }
}
