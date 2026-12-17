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

    List<PaymentRecord> findByState(String state);

    @Query("SELECT COALESCE(SUM(total_amount), 0.00) FROM payments.payments "
            + "WHERE user_id = :userId AND created_at >= :since "
            + "AND state NOT IN ('REJECTED', 'FAILED', 'REFUNDED')")
    BigDecimal sumDailyUserPayments(@Param("userId") Long userId, @Param("since") Instant since);

    @Query("SELECT COUNT(*) FROM payments.payments WHERE user_id = :userId AND created_at >= :since")
    long countRecentPayments(@Param("userId") Long userId, @Param("since") Instant since);
}
