package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import java.time.Instant;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface BillerRequestJdbcRepository extends CrudRepository<BillerRequestRecord, Long> {
    List<BillerRequestRecord> findByPaymentId(Long paymentId);
    List<BillerRequestRecord> findByStatusAndNextRetryAtBefore(String status, Instant now);
}
