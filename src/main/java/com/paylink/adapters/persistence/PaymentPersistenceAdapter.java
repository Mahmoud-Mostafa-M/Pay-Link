package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.IdempotencyKeyRecord;
import com.paylink.adapters.persistence.entity.PaymentRecord;
import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import com.paylink.adapters.persistence.repository.IdempotencyKeyJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentStateHistoryJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for Payment Processing, state history transitions, and idempotency keys.
 */
@Component
public class PaymentPersistenceAdapter {

    private final PaymentJdbcRepository paymentRepo;
    private final PaymentStateHistoryJdbcRepository historyRepo;
    private final IdempotencyKeyJdbcRepository idempotencyRepo;

    public PaymentPersistenceAdapter(
            PaymentJdbcRepository paymentRepo,
            PaymentStateHistoryJdbcRepository historyRepo,
            IdempotencyKeyJdbcRepository idempotencyRepo) {
        this.paymentRepo = paymentRepo;
        this.historyRepo = historyRepo;
        this.idempotencyRepo = idempotencyRepo;
    }

    public Optional<IdempotencyKeyRecord> findIdempotencyKey(String key) {
        return idempotencyRepo.findById(key);
    }

    public void saveIdempotencyKey(IdempotencyKeyRecord record) {
        idempotencyRepo.save(record);
    }

    @Transactional
    public PaymentRecord savePaymentWithTransition(PaymentRecord payment, String fromState, String reason) {
        PaymentRecord saved = paymentRepo.save(payment);
        historyRepo.save(new PaymentStateHistoryRecord(
                null, saved.id(), fromState, saved.state(), reason, Instant.now()));
        return saved;
    }

    public Optional<PaymentRecord> findByReference(String reference) {
        return paymentRepo.findByReference(reference);
    }

    public List<PaymentStateHistoryRecord> getStateHistory(Long paymentId) {
        return historyRepo.findByPaymentIdOrderByCreatedAtAsc(paymentId);
    }

    public BigDecimal getDailySpend(Long userId, Instant startOfDay) {
        return paymentRepo.sumDailySpend(userId, startOfDay);
    }

    public long countRecentAttempts(Long userId, Instant windowStart) {
        return paymentRepo.countRecentAttempts(userId, windowStart);
    }
}
