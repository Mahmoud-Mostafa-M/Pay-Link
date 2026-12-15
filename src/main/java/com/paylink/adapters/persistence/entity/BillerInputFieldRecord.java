package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table("biller_input_fields")
public record BillerInputFieldRecord(
        @Id Long id,
        Long billerId,
        String fieldName,
        String label,
        String validationRegex,
        boolean required) {
}
