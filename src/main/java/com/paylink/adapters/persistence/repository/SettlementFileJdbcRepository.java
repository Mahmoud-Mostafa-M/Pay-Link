package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface SettlementFileJdbcRepository extends CrudRepository<SettlementFileRecord, Long> {
    List<SettlementFileRecord> findByFileDate(LocalDate fileDate);
}
