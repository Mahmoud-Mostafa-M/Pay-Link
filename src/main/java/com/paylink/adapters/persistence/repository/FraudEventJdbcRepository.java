package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.FraudEventRecord;
import org.springframework.data.repository.CrudRepository;

public interface FraudEventJdbcRepository extends CrudRepository<FraudEventRecord, Long> {
}
