package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.TopUpRecord;
import org.springframework.data.repository.CrudRepository;

public interface TopUpJdbcRepository extends CrudRepository<TopUpRecord, Long> {
}
