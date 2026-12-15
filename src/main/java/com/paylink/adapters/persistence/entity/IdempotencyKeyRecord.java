package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("idempotency_keys")
public record IdempotencyKeyRecord(
        @Id String key,
        Long userId,
        Long paymentId,
        String requestHash,
        String storedResponse) {
}
