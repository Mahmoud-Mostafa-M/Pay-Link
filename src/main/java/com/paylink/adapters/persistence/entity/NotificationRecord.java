package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "notifications", schema = "notifications")
public record NotificationRecord(
        @Id Long id,
        Long userId,
        Long paymentId,
        Long templateId,
        String eventId,
        String channel,
        String status,
        int attempts,
        String lastError,
        String payload) {
}
