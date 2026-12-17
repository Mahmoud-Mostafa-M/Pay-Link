package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.HoldRecord;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface HoldJdbcRepository extends CrudRepository<HoldRecord, Long> {
    Optional<HoldRecord> findByPaymentId(Long paymentId);

    @Query("SELECT * FROM accounts.holds WHERE payment_id = :paymentId FOR UPDATE")
    Optional<HoldRecord> findByPaymentIdForUpdate(@Param("paymentId") Long paymentId);
}
