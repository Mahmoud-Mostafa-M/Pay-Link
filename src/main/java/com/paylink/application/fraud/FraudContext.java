package com.paylink.application.fraud;

import com.paylink.adapters.persistence.entity.UserRecord;
import java.math.BigDecimal;
import java.time.Instant;

/** Immutable input shared by the ordered fraud rules. */
public record FraudContext(
        UserRecord user,
        BigDecimal amount,
        BigDecimal totalAmount,
        BigDecimal dailyTotal,
        long recentPaymentCount,
        BigDecimal availableBalance,
        Instant now,
        BigDecimal dailyLimit,
        int maxPayments,
        long velocityWindowSeconds,
        long blockSeconds) {
}
