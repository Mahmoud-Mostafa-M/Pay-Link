package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.util.List;
import org.springframework.data.repository.CrudRepository;

public interface FeeTierJdbcRepository extends CrudRepository<FeeTierRecord, Long> {
    List<FeeTierRecord> findByFeeRuleIdOrderByUpToAmountAsc(Long feeRuleId);
}
