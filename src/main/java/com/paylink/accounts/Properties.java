package com.paylink.accounts;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
@ConfigurationProperties(prefix = "accounts")
record Properties(BigDecimal dailyLimit, BigDecimal verifiedDailyLimit) {
}
