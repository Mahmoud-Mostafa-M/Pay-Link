package com.paylink.accounts;

import com.paylink.accounts.LedgerEntry.BalanceBucket;
import com.paylink.accounts.LedgerEntry.EntryType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Wallet {

    private final List<LedgerEntry> ledgers;

    public Wallet() {
        this.ledgers = new ArrayList<>();
    }

    public List<LedgerEntry> getLedgers() {
        return Collections.unmodifiableList(ledgers);
    }

    public BigDecimal getAvailableBalance() {
        return sumBucket(BalanceBucket.AVAILABLE);
    }

    public BigDecimal getHeldBalance() {
        return sumBucket(BalanceBucket.HELD);
    }

    public void topUp(BigDecimal amount) {
        requirePositive(amount, "Top-up amount must be greater than zero");
        ledgers.add(new LedgerEntry(EntryType.TOP_UP, BalanceBucket.AVAILABLE, amount));
    }

    public boolean holdPayment(BigDecimal paymentAmount) {
        requirePositive(paymentAmount, "Payment amount must be greater than zero");

        if (getAvailableBalance().compareTo(paymentAmount) < 0) {
            return false;
        }

        ledgers.add(new LedgerEntry(EntryType.HOLD, BalanceBucket.AVAILABLE, paymentAmount.negate()));
        ledgers.add(new LedgerEntry(EntryType.HOLD, BalanceBucket.HELD, paymentAmount));
        return true;
    }

    public void releasePayment(BigDecimal paymentAmount) {
        requirePositive(paymentAmount, "Payment amount must be greater than zero");

        if (getHeldBalance().compareTo(paymentAmount) < 0) {
            throw new IllegalStateException("Insufficient held balance to release payment");
        }

        ledgers.add(new LedgerEntry(EntryType.RELEASE, BalanceBucket.HELD, paymentAmount.negate()));
        ledgers.add(new LedgerEntry(EntryType.RELEASE, BalanceBucket.AVAILABLE, paymentAmount));
    }

    public void deduct(BigDecimal paymentAmount) {
        requirePositive(paymentAmount, "Payment amount must be greater than zero");

        if (getHeldBalance().compareTo(paymentAmount) < 0) {
            throw new IllegalStateException("Insufficient held balance to deduct payment");
        }

        ledgers.add(new LedgerEntry(EntryType.DEDUCTION, BalanceBucket.HELD, paymentAmount.negate()));
    }

    private BigDecimal sumBucket(BalanceBucket bucket) {
        BigDecimal total = BigDecimal.ZERO;
        for (LedgerEntry entry : ledgers) {
            if (entry.getBucket() == bucket) {
                total = total.add(entry.getAmount());
            }
        }
        return total;
    }

    private void requirePositive(BigDecimal amount, String message) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(message);
        }
    }
}
