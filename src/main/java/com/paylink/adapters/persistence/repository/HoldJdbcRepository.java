package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.HoldRecord;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface HoldJdbcRepository extends CrudRepository<HoldRecord, Long> {
    Optional<HoldRecord> findByPaymentId(Long paymentId);
}
