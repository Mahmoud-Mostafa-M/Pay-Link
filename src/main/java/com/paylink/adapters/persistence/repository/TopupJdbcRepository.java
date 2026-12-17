package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.TopupRecord;
import org.springframework.data.repository.CrudRepository;

public interface TopupJdbcRepository extends CrudRepository<TopupRecord, Long> {
}
