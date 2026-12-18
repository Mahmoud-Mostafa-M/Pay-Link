package com.paylink.application.fraud;

import java.time.Instant;
import java.sql.Timestamp;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Order(3)
public class VelocityFraudCheck implements FraudCheck {
    private final JdbcTemplate jdbc;
    private final NotificationAndReconciliationPersistenceAdapter audit;

    public VelocityFraudCheck(JdbcTemplate jdbc, NotificationAndReconciliationPersistenceAdapter audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Override
    public String ruleName() {
        return "PAYMENT_VELOCITY";
    }

    @Override
    public Optional<String> rejectionReason(FraudContext context) {
        if (context.recentPaymentCount() <= context.maxPayments()) {
            return Optional.empty();
        }
        Instant blockedUntil = context.now().plusSeconds(context.blockSeconds());
        jdbc.update("UPDATE accounts.users SET blocked_until=? WHERE id=?",
            Timestamp.from(blockedUntil), context.user().id());
        audit.writeAuditLog(null, "AUTO_BLOCK_ACCOUNT", "ACCOUNT", context.user().id(), "ACTIVE",
            blockedUntil.toString(), "Payment velocity limit exceeded");
        return Optional.of("Payment velocity limit exceeded; account blocked temporarily");
    }
}
