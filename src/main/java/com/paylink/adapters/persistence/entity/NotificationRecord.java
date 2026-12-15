package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("notifications")
public record NotificationRecord(
        @Id Long id,
        Long userId,
        Long paymentId,
        Long templateId,
        String channel,
        String status,
        Integer attempts,
        String lastError) {
}
