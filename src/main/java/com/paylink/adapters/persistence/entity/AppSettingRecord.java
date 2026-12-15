package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("app_settings")
public record AppSettingRecord(
        @Id String key,
        String value) {
}
