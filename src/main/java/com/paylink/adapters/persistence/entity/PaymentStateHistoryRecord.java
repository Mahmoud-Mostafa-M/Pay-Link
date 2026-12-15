package com.paylink.adapters.persistence.entity;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("payment_state_history")
public record PaymentStateHistoryRecord(
        @Id Long id,
        Long paymentId,
        String fromState,
        String toState,
        String reason,
        Instant createdAt) {
}
