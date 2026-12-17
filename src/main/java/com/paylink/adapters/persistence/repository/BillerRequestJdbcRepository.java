package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface BillerRequestJdbcRepository extends CrudRepository<BillerRequestRecord, Long> {
    List<BillerRequestRecord> findByPaymentIdOrderByIdAsc(Long paymentId);
}
