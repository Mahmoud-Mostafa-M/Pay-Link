package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.RefundRequestRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface RefundRequestJdbcRepository extends CrudRepository<RefundRequestRecord, Long> {
    List<RefundRequestRecord> findByPaymentId(Long paymentId);
}
