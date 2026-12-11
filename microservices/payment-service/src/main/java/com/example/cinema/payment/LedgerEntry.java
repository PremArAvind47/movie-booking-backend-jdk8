package com.example.cinema.payment;

import java.time.Instant;

/** One line of the ledger. It is never changed or deleted. */
public record LedgerEntry(long seq, String transactionId, String account, Side side, long amountMinor,
                          String currency, String paymentId, Instant at) {

    public enum Side { DEBIT, CREDIT }
}
