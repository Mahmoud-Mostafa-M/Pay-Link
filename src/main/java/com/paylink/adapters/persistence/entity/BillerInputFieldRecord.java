package com.paylink.adapters.persistence.entity;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "biller_input_fields", schema = "catalog")
public record BillerInputFieldRecord(
        @Id Long id,
        Long billerId,
        String fieldName,
        String label,
        String validationRegex,
        boolean required) {
}
