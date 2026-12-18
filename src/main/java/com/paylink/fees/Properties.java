package com.paylink.fees;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.LocalDate;

@ConfigurationProperties(prefix = "fees")
public record Properties(BigDecimal electricity, BigDecimal water,
                  BigDecimal mobileMinimum, BigDecimal mobilePercentage,
                  BigDecimal internetTier1, BigDecimal internetTier2,
                  BigDecimal internetTier1PaymentLimit,
                  BigDecimal promotionFee, LocalDate promotionStartDate, LocalDate promotionEndtDate,
                  String promotionBiller) {}
