package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.PaymentSnapshotRecord;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface PaymentSnapshotJdbcRepository extends CrudRepository<PaymentSnapshotRecord, Long> {
    Optional<PaymentSnapshotRecord> findByBillerReference(String billerReference);
}
