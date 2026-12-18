package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import com.paylink.adapters.persistence.entity.OutboxEventRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import com.paylink.adapters.persistence.repository.BillerRequestJdbcRepository;
import com.paylink.adapters.persistence.repository.OutboxEventJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentStateHistoryJdbcRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCallback;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for `payments` and `integrations` module schemas.
 * Handles optimistic locking (@Version), state history audit trail, composite-PK idempotency keys,
 * transactional outbox events, and biller request logs.
 */
@Component
public class PaymentPersistenceAdapter {

    private final PaymentJdbcRepository paymentRepo;
    private final PaymentStateHistoryJdbcRepository historyRepo;
    private final OutboxEventJdbcRepository outboxRepo;
    private final BillerRequestJdbcRepository billerRequestRepo;
    private final JdbcTemplate jdbcTemplate;

    public PaymentPersistenceAdapter(
            PaymentJdbcRepository paymentRepo,
            PaymentStateHistoryJdbcRepository historyRepo,
            OutboxEventJdbcRepository outboxRepo,
            BillerRequestJdbcRepository billerRequestRepo,
            JdbcTemplate jdbcTemplate) {
        this.paymentRepo = paymentRepo;
        this.historyRepo = historyRepo;
        this.outboxRepo = outboxRepo;
        this.billerRequestRepo = billerRequestRepo;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public PaymentRecord savePaymentWithTransition(
            PaymentRecord payment, String fromState, String reason) {
        PaymentRecord saved = paymentRepo.save(payment);
        historyRepo.save(new PaymentStateHistoryRecord(
                null, saved.id(), fromState, saved.state(), reason, Instant.now()));
        return saved;
    }

    @Transactional
    public PaymentRecord savePaymentTransitionAndOutbox(
            PaymentRecord payment,
            String fromState,
            String reason,
            String eventType,
            String eventPayload) {
        PaymentRecord saved = savePaymentWithTransition(payment, fromState, reason);
        outboxRepo.save(new OutboxEventRecord(
                null, "PAYMENT", saved.id(), eventType, eventPayload, Instant.now(), null));
        return saved;
    }

    public Optional<PaymentRecord> findById(Long id) {
        return paymentRepo.findById(id);
    }

    public Optional<PaymentRecord> findByReference(String reference) {
        return paymentRepo.findByReference(reference);
    }

    public List<PaymentRecord> findByState(String state) {
        return paymentRepo.findByState(state);
    }

    public List<PaymentStateHistoryRecord> getStateHistory(Long paymentId) {
        return historyRepo.findByPaymentIdOrderByIdAsc(paymentId);
    }

    public BigDecimal sumDailyUserPayments(Long userId, Instant since) {
        return paymentRepo.sumDailyUserPayments(userId, since);
    }

    public long countRecentPayments(Long userId, Instant since) {
        return paymentRepo.countRecentPayments(userId, since);
    }

    /**
     * Composite primary key (user_id, key) lookup in `payments.idempotency_keys` (Hard Case #1).
     */
    public Optional<IdempotencyKeyRecord> findIdempotencyKey(Long userId, String key) {
        List<IdempotencyKeyRecord> results = jdbcTemplate.query(
                "SELECT user_id, key, payment_id, request_hash, stored_response "
                        + "FROM payments.idempotency_keys WHERE user_id = ? AND key = ?",
                this::mapIdempotencyRow,
                userId,
                key);
        return results.stream().findFirst();
    }

    /** Serializes concurrent claims for the same key until the caller's transaction commits. */
    public void lockIdempotencyKey(Long userId, String key) {
        jdbcTemplate.execute("SELECT pg_advisory_xact_lock(hashtext(?), hashtext(?))",
                (PreparedStatementCallback<Void>) statement -> {
                    statement.setString(1, String.valueOf(userId));
                    statement.setString(2, key);
                    statement.execute();
                    return null;
                });
    }

    @Transactional
    public void saveIdempotencyKey(IdempotencyKeyRecord record) {
        jdbcTemplate.update(
                "INSERT INTO payments.idempotency_keys (user_id, key, payment_id, request_hash, stored_response) "
                        + "VALUES (?, ?, ?, ?, ?) ON CONFLICT (user_id, key) DO NOTHING",
                record.userId(),
                record.key(),
                record.paymentId(),
                record.requestHash(),
                record.storedResponse());
    }

    public List<OutboxEventRecord> findUnpublishedOutboxEvents(int limit) {
        return outboxRepo.findUnpublished(limit);
    }

    @Transactional
    public void markOutboxEventPublished(Long outboxId) {
        outboxRepo.markPublished(outboxId, Instant.now());
    }

    @Transactional
    public BillerRequestRecord logBillerRequest(BillerRequestRecord request) {
        return billerRequestRepo.save(request);
    }

    public List<BillerRequestRecord> getBillerRequests(Long paymentId) {
        return billerRequestRepo.findByPaymentIdOrderByIdAsc(paymentId);
    }

    public List<String> findDuePaymentReferences(Instant dueAt, int limit) {
        return jdbcTemplate.queryForList(
                "SELECT p.reference FROM payments.payments p "
                        + "JOIN LATERAL (SELECT status, next_retry_at FROM integrations.biller_requests "
                        + "WHERE payment_id=p.id AND next_retry_at IS NOT NULL ORDER BY id DESC LIMIT 1) r ON TRUE "
                        + "WHERE p.state IN ('SENT_TO_BILLER','UNKNOWN') AND r.next_retry_at <= ? "
                        + "AND r.status IN ('UNKNOWN','PENDING_ASYNC') ORDER BY r.next_retry_at LIMIT ?",
                String.class,
                java.sql.Timestamp.from(dueAt),
                limit);
    }

    private IdempotencyKeyRecord mapIdempotencyRow(ResultSet rs, int rowNum) throws SQLException {
        return new IdempotencyKeyRecord(
                rs.getLong("user_id"),
                rs.getString("key"),
                rs.getLong("payment_id"),
                rs.getString("request_hash"),
                rs.getString("stored_response"));
	}

	public Optional<PaymentRecord> findByIdempotencyKey(Long userId, String key) {
        return findIdempotencyKey(userId, key)
                .flatMap(record -> paymentRepo.findById(record.paymentId()));
    }

    public List<PaymentRecord> findPayments(Long userId, String state) {
        if (state != null && !state.isBlank()) {
            return jdbcTemplate.query(
                    "SELECT * FROM payments.payments WHERE user_id = ? AND state = ? ORDER BY id DESC",
                    new org.springframework.jdbc.core.DataClassRowMapper<>(PaymentRecord.class),
                    userId,
                    state);
        }
        return jdbcTemplate.query(
                "SELECT * FROM payments.payments WHERE user_id = ? ORDER BY id DESC",
                new org.springframework.jdbc.core.DataClassRowMapper<>(PaymentRecord.class),
                userId);
    }
}
