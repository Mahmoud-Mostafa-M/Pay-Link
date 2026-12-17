package com.paylink.adapters.persistence.entity;

import java.time.LocalDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

@Table(name = "promotions", schema = "fees")
public record PromotionRecord(
        @Id Long id,
        Long billerId,
        LocalDate startDate,
        LocalDate endDate) {
}
