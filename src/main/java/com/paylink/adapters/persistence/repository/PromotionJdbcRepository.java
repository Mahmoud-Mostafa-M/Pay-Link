package com.paylink.adapters.persistence.repository;

import com.paylink.adapters.persistence.entity.PromotionRecord;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

public interface PromotionJdbcRepository extends CrudRepository<PromotionRecord, Long> {

    @Query("SELECT * FROM fees.promotions WHERE biller_id = :billerId "
            + "AND :today BETWEEN start_date AND end_date LIMIT 1")
    Optional<PromotionRecord> findActivePromotion(@Param("billerId") Long billerId, @Param("today") LocalDate today);
}
