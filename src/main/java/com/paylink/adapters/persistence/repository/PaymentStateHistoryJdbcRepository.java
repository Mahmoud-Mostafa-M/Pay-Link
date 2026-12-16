package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import java.util.List;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface PaymentStateHistoryJdbcRepository extends CrudRepository<PaymentStateHistoryRecord, Long> {

    @Query("SELECT * FROM payments.payment_state_history WHERE payment_id = :paymentId ORDER BY id ASC")
    List<PaymentStateHistoryRecord> findByPaymentIdOrderByIdAsc(@Param("paymentId") Long paymentId);
}
