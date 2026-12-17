package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.FeeRuleRecord;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface FeeRuleJdbcRepository extends CrudRepository<FeeRuleRecord, Long> {
    Optional<FeeRuleRecord> findByBillerId(Long billerId);
}
