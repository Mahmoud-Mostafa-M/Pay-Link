package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.PaymentRecord;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface PaymentJdbcRepository extends CrudRepository<PaymentRecord, Long> {
    Optional<PaymentRecord> findByReference(String reference);
    List<PaymentRecord> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<PaymentRecord> findByState(String state);

    @Query("SELECT COALESCE(SUM(bill_amount), 0.00) FROM payments "
            + "WHERE user_id = :userId AND state IN ('FUNDS_HELD', 'SENT_TO_BILLER', 'UNKNOWN', 'COMPLETED') "
            + "AND created_at >= :since")
    BigDecimal sumDailySpend(@Param("userId") Long userId, @Param("since") Instant since);

    @Query("SELECT COUNT(*) FROM payments WHERE user_id = :userId AND created_at >= :since")
    long countRecentAttempts(@Param("userId") Long userId, @Param("since") Instant since);
}
