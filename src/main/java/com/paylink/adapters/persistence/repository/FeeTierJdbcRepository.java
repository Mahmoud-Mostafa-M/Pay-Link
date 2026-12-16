package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.FeeTierRecord;
import java.util.List;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface FeeTierJdbcRepository extends CrudRepository<FeeTierRecord, Long> {

    @Query("SELECT * FROM fees.fee_tiers WHERE fee_rule_id = :ruleId ORDER BY up_to_amount ASC")
    List<FeeTierRecord> findByFeeRuleIdOrderByUpToAmountAsc(@Param("ruleId") Long ruleId);
}
