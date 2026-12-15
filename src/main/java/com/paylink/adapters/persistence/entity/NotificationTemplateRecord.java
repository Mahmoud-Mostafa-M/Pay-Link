package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("notification_templates")
public record NotificationTemplateRecord(
        @Id Long id,
        String code,
        String channel,
        String body) {
}
