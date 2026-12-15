package com.paylink.adapters.persistence;

import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.BillerRequestRecord;
import com.paylink.adapters.persistence.repository.BillerInputFieldJdbcRepository;
import com.paylink.adapters.persistence.repository.BillerJdbcRepository;
import com.paylink.adapters.persistence.repository.BillerRequestJdbcRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Persistence adapter for Biller Catalog and Biller Request audit logs.
 */
@Component
public class BillerCatalogPersistenceAdapter {

    private final BillerJdbcRepository billerRepo;
    private final BillerInputFieldJdbcRepository fieldRepo;
    private final BillerRequestJdbcRepository requestRepo;

    public BillerCatalogPersistenceAdapter(
            BillerJdbcRepository billerRepo,
            BillerInputFieldJdbcRepository fieldRepo,
            BillerRequestJdbcRepository requestRepo) {
        this.billerRepo = billerRepo;
        this.fieldRepo = fieldRepo;
        this.requestRepo = requestRepo;
    }

    public List<BillerRecord> findAllActiveBillers() {
        return billerRepo.findByActiveTrue();
    }

    public Optional<BillerRecord> findByCode(String code) {
        return billerRepo.findByCode(code);
    }

    public BillerRecord saveBiller(BillerRecord biller) {
        return billerRepo.save(biller);
    }

    public List<BillerInputFieldRecord> findInputFields(Long billerId) {
        return fieldRepo.findByBillerId(billerId);
    }

    public BillerRequestRecord logBillerRequest(BillerRequestRecord request) {
        return requestRepo.save(request);
    }
}
