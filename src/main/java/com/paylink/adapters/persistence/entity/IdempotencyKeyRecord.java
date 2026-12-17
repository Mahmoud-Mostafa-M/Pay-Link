package com.paylink.adapters.persistence.entity;

import org.springframework.data.relational.core.mapping.Table;

@Table(name = "idempotency_keys", schema = "payments")
public record IdempotencyKeyRecord(
        Long userId,
        String key,
        Long paymentId,
        String requestHash,
        String storedResponse) {
}
