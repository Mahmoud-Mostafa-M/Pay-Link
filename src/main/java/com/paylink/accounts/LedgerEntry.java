package com.paylink.accounts;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class LedgerEntry {

    public enum EntryType {
        TOP_UP,
        HOLD,
        RELEASE,
        DEDUCTION
    }

    public enum BalanceBucket {
        AVAILABLE,
        HELD
    }

    private final UUID id;
    private final EntryType type;
    private final BalanceBucket bucket;
    private final BigDecimal amount;
    private final Instant occurredAt;

    public LedgerEntry(EntryType type, BalanceBucket bucket, BigDecimal amount) {
        this.id = UUID.randomUUID();
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.bucket = Objects.requireNonNull(bucket, "bucket must not be null");
        this.amount = Objects.requireNonNull(amount, "amount must not be null");
        this.occurredAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public EntryType getType() {
        return type;
    }

    public BalanceBucket getBucket() {
        return bucket;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
