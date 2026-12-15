package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.PaymentStateHistoryRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface PaymentStateHistoryJdbcRepository extends CrudRepository<PaymentStateHistoryRecord, Long> {
    List<PaymentStateHistoryRecord> findByPaymentIdOrderByCreatedAtAsc(Long paymentId);
}
