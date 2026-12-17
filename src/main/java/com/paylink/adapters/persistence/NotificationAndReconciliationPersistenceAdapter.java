package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.AuditLogRecord;
import com.paylink.adapters.persistence.entity.FraudEventRecord;
import com.paylink.adapters.persistence.entity.NotificationRecord;
import com.paylink.adapters.persistence.entity.NotificationTemplateRecord;
import com.paylink.adapters.persistence.entity.PaymentSnapshotRecord;
import com.paylink.adapters.persistence.entity.ReconciliationDifferenceRecord;
import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import com.paylink.adapters.persistence.entity.SettlementRecord;
import com.paylink.adapters.persistence.repository.AuditLogJdbcRepository;
import com.paylink.adapters.persistence.repository.FraudEventJdbcRepository;
import com.paylink.adapters.persistence.repository.NotificationJdbcRepository;
import com.paylink.adapters.persistence.repository.NotificationTemplateJdbcRepository;
import com.paylink.adapters.persistence.repository.PaymentSnapshotJdbcRepository;
import com.paylink.adapters.persistence.repository.ReconciliationDifferenceJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementFileJdbcRepository;
import com.paylink.adapters.persistence.repository.SettlementRecordJdbcRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistence adapter for `fraud`, `notifications`, `reconciliation`, and `audit` schemas.
 * Enforces ADR-003 event deduplication (`event_id`, `channel`) and monotonic version ordering
 * on `reconciliation.payment_snapshots`.
 */
@Component
public class NotificationAndReconciliationPersistenceAdapter {

    private final FraudEventJdbcRepository fraudRepo;
    private final NotificationTemplateJdbcRepository templateRepo;
    private final NotificationJdbcRepository notificationRepo;
    private final PaymentSnapshotJdbcRepository snapshotRepo;
    private final SettlementFileJdbcRepository fileRepo;
    private final SettlementRecordJdbcRepository settlementRecordRepo;
    private final ReconciliationDifferenceJdbcRepository diffRepo;
    private final AuditLogJdbcRepository auditRepo;

    public NotificationAndReconciliationPersistenceAdapter(
            FraudEventJdbcRepository fraudRepo,
            NotificationTemplateJdbcRepository templateRepo,
            NotificationJdbcRepository notificationRepo,
            PaymentSnapshotJdbcRepository snapshotRepo,
            SettlementFileJdbcRepository fileRepo,
            SettlementRecordJdbcRepository settlementRecordRepo,
            ReconciliationDifferenceJdbcRepository diffRepo,
            AuditLogJdbcRepository auditRepo) {
        this.fraudRepo = fraudRepo;
        this.templateRepo = templateRepo;
        this.notificationRepo = notificationRepo;
        this.snapshotRepo = snapshotRepo;
        this.fileRepo = fileRepo;
        this.settlementRecordRepo = settlementRecordRepo;
        this.diffRepo = diffRepo;
        this.auditRepo = auditRepo;
    }

    @Transactional
    public FraudEventRecord recordFraudEvent(FraudEventRecord event) {
        return fraudRepo.save(event);
    }

    public List<FraudEventRecord> getUserFraudEvents(Long userId) {
        return fraudRepo.findByUserIdOrderByIdAsc(userId);
    }

    @Transactional
    public NotificationTemplateRecord saveTemplate(NotificationTemplateRecord template) {
        return templateRepo.save(template);
    }

    public Optional<NotificationTemplateRecord> findTemplate(String code, String channel) {
        return templateRepo.findByCodeAndChannel(code, channel);
    }

    /**
     * Deduplicates broker redeliveries via unique `(event_id, channel)` constraint (ADR-002 / ADR-003).
     */
    @Transactional
    public NotificationRecord createNotificationIfNotExists(NotificationRecord notification) {
        return notificationRepo.findByEventIdAndChannel(notification.eventId(), notification.channel())
                .orElseGet(() -> notificationRepo.save(notification));
    }

    @Transactional
    public NotificationRecord updateNotification(NotificationRecord notification) {
        return notificationRepo.save(notification);
    }

    public List<NotificationRecord> findRetryableNotifications(int maxAttempts) {
        return notificationRepo.findByStatusAndAttemptsLessThan("PENDING", maxAttempts);
    }

    /**
     * Updates Reconciliation's local `payment_snapshots` projection only if the incoming event
     * carries a newer `payments.version` (ADR-003).
     */
    @Transactional
    public PaymentSnapshotRecord upsertPaymentSnapshotIfNewer(PaymentSnapshotRecord incoming) {
        Optional<PaymentSnapshotRecord> existingOpt = snapshotRepo.findById(incoming.paymentId());
        if (existingOpt.isPresent()) {
            PaymentSnapshotRecord existing = existingOpt.get();
            if (incoming.version() <= existing.version()) {
                return existing;
            }
            PaymentSnapshotRecord updated = new PaymentSnapshotRecord(
                    incoming.paymentId(),
                    incoming.version(),
                    incoming.billerReference(),
                    incoming.billerId(),
                    incoming.amount(),
                    incoming.state(),
                    Instant.now(),
                    false);
            return snapshotRepo.save(updated).asExisting();
        }
        PaymentSnapshotRecord toInsert = new PaymentSnapshotRecord(
                incoming.paymentId(),
                incoming.version(),
                incoming.billerReference(),
                incoming.billerId(),
                incoming.amount(),
                incoming.state(),
                incoming.updatedAt() != null ? incoming.updatedAt() : Instant.now(),
                true);
        return snapshotRepo.save(toInsert).asExisting();
    }


    public Optional<PaymentSnapshotRecord> findSnapshotByBillerReference(String billerReference) {
        return snapshotRepo.findByBillerReference(billerReference);
    }

    @Transactional
    public SettlementFileRecord saveSettlementFile(SettlementFileRecord file) {
        return fileRepo.save(file);
    }

    @Transactional
    public SettlementRecord saveSettlementRecord(SettlementRecord record) {
        return settlementRecordRepo.save(record);
    }

    public List<SettlementRecord> getSettlementRecords(Long fileId) {
        return settlementRecordRepo.findByFileId(fileId);
    }

    @Transactional
    public ReconciliationDifferenceRecord saveReconciliationDifference(ReconciliationDifferenceRecord diff) {
        return diffRepo.save(diff);
    }

    public List<ReconciliationDifferenceRecord> getReconciliationDifferences(Long fileId) {
        return diffRepo.findByFileId(fileId);
    }

    @Transactional
    public AuditLogRecord writeAuditLog(
            Long actorId,
            String action,
            String entityType,
            Long entityId,
            String oldValue,
            String newValue,
            String reason) {
        return auditRepo.save(new AuditLogRecord(
                null, actorId, action, entityType, entityId, oldValue, newValue, reason, Instant.now()));
    }

    public List<AuditLogRecord> getAuditLogs(String entityType, Long entityId) {
        return auditRepo.findByEntityTypeAndEntityIdOrderByIdAsc(entityType, entityId);
    }
}
