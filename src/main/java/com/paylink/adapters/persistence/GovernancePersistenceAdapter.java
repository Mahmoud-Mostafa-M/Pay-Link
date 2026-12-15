package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.AppSettingRecord;
import com.paylink.adapters.persistence.entity.AuditLogRecord;
import com.paylink.adapters.persistence.entity.FeeRuleRecord;
import com.paylink.adapters.persistence.entity.FeeTierRecord;
import com.paylink.adapters.persistence.entity.FraudEventRecord;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import com.paylink.adapters.persistence.entity.PromotionRecord;
import com.paylink.adapters.persistence.entity.ReconciliationDifferenceRecord;
import com.paylink.adapters.persistence.entity.RefundRequestRecord;
import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import com.paylink.adapters.persistence.entity.SettlementRecordRow;
import com.paylink.adapters.persistence.repository.AppSettingJdbcRepository;
import com.paylink.adapters.persistence.repository.AuditLogJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeRuleJdbcRepository;
import com.paylink.adapters.persistence.repository.FeeTierJdbcRepository;
import com.paylink.adapters.persistence.repository.FraudEventJdbcRepository;
import com.paylink.adapters.persistence.repository.NotificationJdbcRepository;
import com.paylink.adapters.persistence.repository.PromotionJdbcRepository;
import com.paylink.adapters.persistence.repository.ReconciliationDifferenceJdbcRepository;
import com.paylink.adapters.persistence.repository.RefundRequestJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementFileJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementRecordJdbcRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Persistence adapter covering Fees, Settings, Fraud Events, Notifications,
 * Reconciliation, Refunds, and Audit Logs.
 */
@Component
public class GovernancePersistenceAdapter {

    private final FeeRuleJdbcRepository feeRuleRepo;
    private final FeeTierJdbcRepository feeTierRepo;
    private final PromotionJdbcRepository promotionRepo;
    private final AppSettingJdbcRepository settingRepo;
    private final FraudEventJdbcRepository fraudRepo;
    private final NotificationJdbcRepository notificationRepo;
    private final SettlementFileJdbcRepository settlementFileRepo;
    private final SettlementRecordJdbcRepository settlementRecordRepo;
    private final ReconciliationDifferenceJdbcRepository diffRepo;
    private final AuditLogJdbcRepository auditRepo;
    private final RefundRequestJdbcRepository refundRepo;

    public GovernancePersistenceAdapter(
            FeeRuleJdbcRepository feeRuleRepo,
            FeeTierJdbcRepository feeTierRepo,
            PromotionJdbcRepository promotionRepo,
            AppSettingJdbcRepository settingRepo,
            FraudEventJdbcRepository fraudRepo,
            NotificationJdbcRepository notificationRepo,
            SettlementFileJdbcRepository settlementFileRepo,
            SettlementRecordJdbcRepository settlementRecordRepo,
            ReconciliationDifferenceJdbcRepository diffRepo,
            AuditLogJdbcRepository auditRepo,
            RefundRequestJdbcRepository refundRepo) {
        this.feeRuleRepo = feeRuleRepo;
        this.feeTierRepo = feeTierRepo;
        this.promotionRepo = promotionRepo;
        this.settingRepo = settingRepo;
        this.fraudRepo = fraudRepo;
        this.notificationRepo = notificationRepo;
        this.settlementFileRepo = settlementFileRepo;
        this.settlementRecordRepo = settlementRecordRepo;
        this.diffRepo = diffRepo;
        this.auditRepo = auditRepo;
        this.refundRepo = refundRepo;
    }

    public Optional<FeeRuleRecord> findFeeRule(Long billerId) {
        return feeRuleRepo.findByBillerId(billerId);
    }

    public List<FeeTierRecord> findFeeTiers(Long feeRuleId) {
        return feeTierRepo.findByFeeRuleIdOrderByUpToAmountAsc(feeRuleId);
    }

    public Optional<PromotionRecord> findActivePromotion(Long billerId, LocalDate date) {
        return promotionRepo.findActivePromotion(billerId, date);
    }

    public Optional<String> getSetting(String key) {
        return settingRepo.findById(key).map(AppSettingRecord::value);
    }

    public void saveSetting(String key, String value) {
        settingRepo.save(new AppSettingRecord(key, value));
    }

    public void recordFraudEvent(Long userId, Long paymentId, String ruleName, String result) {
        fraudRepo.save(new FraudEventRecord(null, userId, paymentId, ruleName, result, Instant.now()));
    }

    public NotificationRecord saveNotification(NotificationRecord notification) {
        return notificationRepo.save(notification);
    }

    public SettlementFileRecord saveSettlementFile(SettlementFileRecord file) {
        return settlementFileRepo.save(file);
    }

    public SettlementRecordRow saveSettlementRow(SettlementRecordRow row) {
        return settlementRecordRepo.save(row);
    }

    public ReconciliationDifferenceRecord saveDifference(ReconciliationDifferenceRecord diff) {
        return diffRepo.save(diff);
    }

    public void writeAuditLog(Long actorId, String action, String entityType, Long entityId,
                              String oldValue, String newValue, String reason) {
        auditRepo.save(new AuditLogRecord(
                null, actorId, action, entityType, entityId, oldValue, newValue, reason, Instant.now()));
    }

    public RefundRequestRecord saveRefundRequest(RefundRequestRecord request) {
        return refundRepo.save(request);
    }
}
