package com.paylink.adapters.web.dto;

import java.time.Instant;

public record PaymentResponse(
        Long id,
        String reference,
        Long userId,
        Long agentId,
        Long billerId,
        String billNumber,
        String billAmount,
        String feeAmount,
        String totalAmount,
        String state,
        String failureReason,
        Instant createdAt,
        Instant updatedAt) {
}
