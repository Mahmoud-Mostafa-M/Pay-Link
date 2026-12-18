package com.paylink.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.paylink.adapters.persistence.entity.UserRecord;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.application.fraud.AccountStatusFraudCheck;
import com.paylink.application.fraud.DailyLimitFraudCheck;
import com.paylink.application.fraud.FraudCheckChain;
import com.paylink.application.fraud.FraudContext;
import com.paylink.application.fraud.PaymentAmountFraudCheck;
import com.paylink.application.fraud.VelocityFraudCheck;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class FraudCheckChainTest {
    private final Instant now = Instant.parse("2026-12-18T12:00:00Z");
    private final UserRecord user = new UserRecord(4L, "User", "010", "u@x", "hash",
            "CUSTOMER", "BASIC", "ACTIVE", null);

    @Test
    void shouldPassWhenChecksAllSucceed() {
        FraudCheckChain chain = chain(mock(JdbcTemplate.class));
        assertTrue(chain.evaluate(context(user, "100.00", "0.00", 1, "500.00")).isEmpty());
    }

    @Test
    void shouldRejectBlockedAccountAndOutOfRangeAmount() {
        FraudCheckChain chain = chain(mock(JdbcTemplate.class));
        UserRecord blocked = new UserRecord(4L, "User", "010", "u@x", "hash",
                "CUSTOMER", "BASIC", "BLOCKED", null);
        assertEquals("ACCOUNT_STATUS", chain.evaluate(context(blocked, "100.00", "0.00", 1, "500.00"))
                .orElseThrow().ruleName());
        assertEquals("SINGLE_PAYMENT_LIMIT", chain.evaluate(context(user, "4.99", "0.00", 1, "500.00"))
                .orElseThrow().ruleName());
    }

    @Test
    void shouldTemporarilyBlockAccountAtVelocityThreshold() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FraudCheckChain chain = chain(jdbc);
                assertEquals("PAYMENT_VELOCITY", chain.evaluate(context(user, "100.00", "0.00", 6, "500.00"))
                .orElseThrow().ruleName());
        verify(jdbc).update(eq("UPDATE accounts.users SET blocked_until=? WHERE id=?"), any(), eq(4L));
    }

        @Test
        void shouldAllowExactlyFiveAttemptsWithinTheWindow() {
                assertTrue(chain(mock(JdbcTemplate.class))
                                .evaluate(context(user, "100.00", "0.00", 5, "500.00")).isEmpty());
        }

    @Test
    void shouldRejectDailyLimitAndInsufficientBalance() {
        FraudCheckChain chain = chain(mock(JdbcTemplate.class));
        assertEquals("DAILY_PAYMENT_LIMIT", chain.evaluate(context(user, "100.00", "4950.00", 1, "500.00"))
                .orElseThrow().ruleName());
        assertEquals("DAILY_PAYMENT_LIMIT", chain.evaluate(context(user, "100.00", "0.00", 1, "50.00"))
                .orElseThrow().ruleName());
    }

    private FraudCheckChain chain(JdbcTemplate jdbc) {
        return new FraudCheckChain(List.of(
                new AccountStatusFraudCheck(), new PaymentAmountFraudCheck(),
                new VelocityFraudCheck(jdbc, mock(NotificationAndReconciliationPersistenceAdapter.class)),
                new DailyLimitFraudCheck()));
    }

    private FraudContext context(UserRecord account, String amount, String daily, long recent, String available) {
        BigDecimal value = new BigDecimal(amount);
        return new FraudContext(account, value, value.add(new BigDecimal("2.50")), new BigDecimal(daily), recent,
                new BigDecimal(available), now, new BigDecimal("5000.00"), 5, 60, 600);
    }
}
