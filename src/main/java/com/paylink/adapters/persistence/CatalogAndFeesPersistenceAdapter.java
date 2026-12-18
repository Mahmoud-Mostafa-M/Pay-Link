package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.AppSettingRecord;
import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.FeeRuleRecord;
import com.paylink.adapters.persistence.entity.FeeTierRecord;
import com.paylink.adapters.persistence.entity.PromotionRecord;
import com.paylink.adapters.persistence.repository.AppSettingJdbcRepository;
import com.paylink.adapters.persistence.repository.BillerInputFieldJdbcRepository;
import com.paylink.adapters.persistence.repository.BillerJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeRuleJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeTierJdbcRepository;
import com.paylink.adapters.persistence.repository.PromotionJdbcRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for `catalog` and `fees` module schemas.
 */
@Component
public class CatalogAndFeesPersistenceAdapter {

    private final BillerJdbcRepository billerRepo;
    private final BillerInputFieldJdbcRepository inputFieldRepo;
    private final FeeRuleJdbcRepository feeRuleRepo;
    private final FeeTierJdbcRepository feeTierRepo;
    private final PromotionJdbcRepository promotionRepo;
    private final AppSettingJdbcRepository appSettingRepo;

    public CatalogAndFeesPersistenceAdapter(
            BillerJdbcRepository billerRepo,
            BillerInputFieldJdbcRepository inputFieldRepo,
            FeeRuleJdbcRepository feeRuleRepo,
            FeeTierJdbcRepository feeTierRepo,
            PromotionJdbcRepository promotionRepo,
            AppSettingJdbcRepository appSettingRepo) {
        this.billerRepo = billerRepo;
        this.inputFieldRepo = inputFieldRepo;
        this.feeRuleRepo = feeRuleRepo;
        this.feeTierRepo = feeTierRepo;
        this.promotionRepo = promotionRepo;
        this.appSettingRepo = appSettingRepo;
    }

    @Transactional
    public BillerRecord saveBiller(BillerRecord biller) {
        return billerRepo.save(biller);
    }

    public List<BillerRecord> listActiveBillers() {
        return billerRepo.findByActiveTrue();
    }

    public List<BillerRecord> listBillers(boolean includeInactive) {
        return includeInactive ? billerRepo.findAllByOrderByIdAsc() : billerRepo.findByActiveTrue();
    }

    public Optional<BillerRecord> findBillerByCode(String code) {
        return billerRepo.findByCodeIgnoreCase(code);
    }

    @Transactional
    public BillerInputFieldRecord saveBillerInputField(BillerInputFieldRecord field) {
        return inputFieldRepo.save(field);
    }

    public List<BillerInputFieldRecord> getBillerInputFields(Long billerId) {
        return inputFieldRepo.findByBillerId(billerId);
    }

    @Transactional
    public FeeRuleRecord saveFeeRule(FeeRuleRecord rule) {
        return feeRuleRepo.save(rule);
    }

    public Optional<FeeRuleRecord> findFeeRuleByBillerId(Long billerId) {
        return feeRuleRepo.findByBillerId(billerId);
    }

    @Transactional
    public FeeTierRecord saveFeeTier(FeeTierRecord tier) {
        return feeTierRepo.save(tier);
    }

    public List<FeeTierRecord> getFeeTiers(Long feeRuleId) {
        return feeTierRepo.findByFeeRuleIdOrderByUpToAmountAsc(feeRuleId);
    }

    @Transactional
    public PromotionRecord savePromotion(PromotionRecord promotion) {
        return promotionRepo.save(promotion);
    }

    public Optional<PromotionRecord> findActivePromotion(Long billerId, LocalDate date) {
        return promotionRepo.findActivePromotion(billerId, date);
    }

    public Optional<String> getSetting(String key) {
        return appSettingRepo.findById(key).map(AppSettingRecord::value);
    }

    @Transactional
    public void upsertSetting(String key, String value) {
        appSettingRepo.save(new AppSettingRecord(key, value));
	}

	public Optional<BillerRecord> findBillerById(Long id) {
        return billerRepo.findById(id);
    }
}
