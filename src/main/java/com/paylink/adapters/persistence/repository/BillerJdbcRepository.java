package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.BillerRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.CrudRepository;

public interface BillerJdbcRepository extends CrudRepository<BillerRecord, Long> {
    Optional<BillerRecord> findByCodeIgnoreCase(String code);

    List<BillerRecord> findByActiveTrue();

    List<BillerRecord> findAllByOrderByIdAsc();
}
