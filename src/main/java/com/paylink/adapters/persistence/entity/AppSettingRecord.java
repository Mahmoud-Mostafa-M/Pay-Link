package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "app_settings", schema = "fees")
public record AppSettingRecord(
        @Id String key,
        String value) {
}
