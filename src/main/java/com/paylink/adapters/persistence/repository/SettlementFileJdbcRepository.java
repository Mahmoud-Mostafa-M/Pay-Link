package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import org.springframework.data.repository.CrudRepository;

public interface SettlementFileJdbcRepository extends CrudRepository<SettlementFileRecord, Long> {
}
