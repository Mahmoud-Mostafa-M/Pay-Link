package com.paylink.adapters.persistence.entity;

import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.Persistable;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "payment_snapshots", schema = "reconciliation")
public record PaymentSnapshotRecord(
        @Id Long paymentId,
        int version,
        String billerReference,
        Long billerId,
        BigDecimal amount,
        String state,
        Instant updatedAt,
        @Transient boolean isNewRecord) implements Persistable<Long> {

    public PaymentSnapshotRecord(
            Long paymentId,
            int version,
            String billerReference,
            Long billerId,
            BigDecimal amount,
            String state,
            Instant updatedAt) {
        this(paymentId, version, billerReference, billerId, amount, state, updatedAt, false);
    }

    public PaymentSnapshotRecord asNew() {
        return new PaymentSnapshotRecord(
                paymentId, version, billerReference, billerId, amount, state, updatedAt, true);
    }

    public PaymentSnapshotRecord asExisting() {
        return new PaymentSnapshotRecord(
                paymentId, version, billerReference, billerId, amount, state, updatedAt, false);
    }

    @Override
    public Long getId() {
        return paymentId;
    }

    @Override
    @Transient
    public boolean isNew() {
        return isNewRecord;
    }
}
