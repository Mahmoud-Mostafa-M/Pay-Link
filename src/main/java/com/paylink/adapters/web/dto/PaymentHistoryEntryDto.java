package com.paylink.adapters.web.dto;

import java.time.Instant;

public record PaymentHistoryEntryDto(
        Long id,
        Long paymentId,
        String fromState,
        String toState,
        String reason,
        Instant createdAt) {
}
