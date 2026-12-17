package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface BillerInputFieldJdbcRepository extends CrudRepository<BillerInputFieldRecord, Long> {
    List<BillerInputFieldRecord> findByBillerId(Long billerId);
}
