package com.paylink.adapters.web;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.FeeRuleRecord;
import com.paylink.adapters.persistence.entity.PromotionRecord;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Administrative catalog, fee, settings, reporting and audit API. */
@RestController
@RequestMapping("/api")
public class AdminController {
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
    private final JdbcTemplate jdbc;
    private final CatalogAndFeesPersistenceAdapter catalog;
    private final NotificationAndReconciliationPersistenceAdapter audit;

    public AdminController(
            JdbcTemplate jdbc,
            CatalogAndFeesPersistenceAdapter catalog,
            NotificationAndReconciliationPersistenceAdapter audit) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.audit = audit;
    }

    @PostMapping("/admin/billers")
    @Transactional
    public Map<String, Object> createBiller(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        String code = required(body, "code").toUpperCase();
        if (catalog.findBillerByCode(code).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Biller already exists: " + code);
        }
        List<Map<String, Object>> services = maps(body.get("services"));
        Map<String, Object> service = services.isEmpty() ? Map.of() : services.getFirst();
        String serviceCode = string(service, "serviceCode", "GENERAL");
        String protocol = protocolFor(code);
        BillerRecord biller = catalog.saveBiller(new BillerRecord(
                null, code, required(body, "name"), serviceCode, protocol,
                decimal(service, "minAmount", "5.00"), decimal(service, "maxAmount", "10000.00"), true));
        saveServiceData(biller, service);
        audit.writeAuditLog(actorId, "CREATE_BILLER", "BILLER", biller.id(), null, code, "Biller created");
        return billerView(biller);
    }

    @PutMapping("/admin/billers/{code}")
    @Transactional
    public Map<String, Object> updateBiller(
            @PathVariable String code,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        BillerRecord old = findBiller(code);
        BillerRecord updated = catalog.saveBiller(new BillerRecord(
                old.id(), old.code(), string(body, "name", old.name()), old.serviceType(), old.protocol(),
                old.minAmount(), old.maxAmount(), bool(body, "active", old.active())));
        audit.writeAuditLog(actorId, "UPDATE_BILLER", "BILLER", old.id(), old.name(), updated.name(),
                string(body, "reason", "Biller configuration updated"));
        return billerView(updated);
    }

    @PostMapping("/admin/billers/{code}/services")
    @Transactional
    public Map<String, Object> createService(
            @PathVariable String code,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        BillerRecord old = findBiller(code);
        String serviceCode = required(body, "serviceCode");
        BillerRecord updated = catalog.saveBiller(new BillerRecord(
                old.id(), old.code(), old.name(), serviceCode, old.protocol(),
                decimal(body, "minAmount", "5.00"), decimal(body, "maxAmount", "10000.00"), old.active()));
        saveServiceData(updated, body);
        audit.writeAuditLog(actorId, "CREATE_BILLER_SERVICE", "BILLER", old.id(), null, serviceCode,
                "Service configuration created");
        return serviceView(updated);
    }

    @PutMapping("/admin/billers/{code}/services/{serviceCode}")
    @Transactional
    public Map<String, Object> updateService(
            @PathVariable String code,
            @PathVariable String serviceCode,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        BillerRecord old = findBiller(code);
        if (!old.serviceType().equalsIgnoreCase(serviceCode)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found: " + serviceCode);
        }
        String nextCode = string(body, "serviceCode", old.serviceType());
        BillerRecord updated = catalog.saveBiller(new BillerRecord(
                old.id(), old.code(), old.name(), nextCode, old.protocol(),
                decimal(body, "minAmount", old.minAmount().toPlainString()),
                decimal(body, "maxAmount", old.maxAmount().toPlainString()),
                bool(body, "active", old.active())));
        saveServiceData(updated, body);
        audit.writeAuditLog(actorId, "UPDATE_BILLER_SERVICE", "BILLER", old.id(), serviceCode, nextCode,
                string(body, "reason", "Service configuration updated"));
        return serviceView(updated);
    }

    @PutMapping("/admin/promotions")
    @Transactional
    public Map<String, Object> configurePromotion(
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        BillerRecord biller = findBiller(required(body, "billerCode"));
        LocalDate start = LocalDate.parse(required(body, "startDate").substring(0, 10));
        LocalDate end = LocalDate.parse(required(body, "endDate").substring(0, 10));
        if (end.isBefore(start)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endDate must not precede startDate");
        }
        PromotionRecord promotion = catalog.savePromotion(new PromotionRecord(null, biller.id(), start, end));
        audit.writeAuditLog(actorId, "CONFIGURE_PROMOTION", "BILLER", biller.id(), null,
                start + ".." + end, "Promotion configured");
        return Map.of("id", promotion.id(), "billerCode", biller.code(), "startDate", start,
                "endDate", end, "active", bool(body, "active", true));
    }

    @GetMapping("/admin/settings")
    public List<Map<String, Object>> listSettings() {
        return jdbc.queryForList("SELECT key, value FROM fees.app_settings ORDER BY key");
    }

    @PutMapping("/admin/settings/{key}")
    @Transactional
    public Map<String, Object> updateSetting(
            @PathVariable String key,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Actor-Id", required = false) Long actorId) {
        String value = required(body, "value");
        String previous = catalog.getSetting(key).orElse(null);
        catalog.upsertSetting(key, value);
        audit.writeAuditLog(actorId, "UPDATE_SETTING", "SETTING", null, previous, value,
                string(body, "reason", "Setting updated"));
        return Map.of("key", key, "value", value);
    }

    @GetMapping("/admin/reports/daily-totals")
    public Map<String, Object> dailyTotals(@RequestParam LocalDate date) {
        var start = date.atStartOfDay(CAIRO).toInstant();
        var end = date.plusDays(1).atStartOfDay(CAIRO).toInstant();
        Map<String, Object> totals = jdbc.queryForMap(
                "SELECT COUNT(*) AS payment_count, COALESCE(SUM(total_amount),0) AS payment_total, "
                        + "COALESCE(SUM(CASE WHEN state='COMPLETED' THEN fee_amount ELSE 0 END),0) AS fees_earned "
                        + "FROM payments.payments WHERE created_at >= ? AND created_at < ?",
                        Timestamp.from(start), Timestamp.from(end));
        List<Map<String, Object>> failures = jdbc.queryForList(
                "SELECT b.code AS biller_code, COUNT(*) AS failures FROM payments.payments p "
                        + "JOIN catalog.billers b ON b.id=p.biller_id "
                        + "WHERE p.created_at >= ? AND p.created_at < ? AND p.state IN ('FAILED','REFUNDED') "
                        + "GROUP BY b.code ORDER BY b.code", Timestamp.from(start), Timestamp.from(end));
        BigDecimal commissions = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount),0) FROM accounts.ledger_entries WHERE entry_type='COMMISSION' "
                        + "AND created_at >= ? AND created_at < ?", BigDecimal.class,
                    Timestamp.from(start), Timestamp.from(end));
        return Map.of("date", date, "paymentCount", totals.get("payment_count"),
                "paymentTotal", money(totals.get("payment_total")), "feesEarned", money(totals.get("fees_earned")),
                "commissionsPaid", commissions == null ? "0.00" : commissions.toPlainString(),
                "failuresPerBiller", failures);
    }

    @GetMapping("/admin/audit-logs")
    public List<Map<String, Object>> auditLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) Long entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        validatePage(page, size);
        StringBuilder sql = new StringBuilder("SELECT id, actor_id, action, entity_type, entity_id, "
                + "reason AS details, created_at FROM audit.audit_logs WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (entityType != null && !entityType.isBlank()) {
            sql.append(" AND entity_type=?");
            args.add(entityType);
        }
        if (entityId != null) {
            sql.append(" AND entity_id=?");
            args.add(entityId);
        }
        sql.append(" ORDER BY id DESC LIMIT ? OFFSET ?");
        args.add(size);
        args.add(page * size);
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    private void saveServiceData(BillerRecord biller, Map<String, Object> service) {
        Object fieldsValue = service.get("fields");
        if (fieldsValue instanceof List<?> fields) {
            for (Object value : fields) {
                if (value instanceof Map<?, ?> field) {
                    catalog.saveBillerInputField(new BillerInputFieldRecord(
                            null, biller.id(), String.valueOf(field.get("fieldName")),
                            String.valueOf(field.get("label")), null,
                            !Boolean.FALSE.equals(field.get("required"))));
                }
            }
        }
        String type = string(service, "feeType", "FIXED").toUpperCase();
        BigDecimal fee = switch (type) {
            case "PERCENT" -> new BigDecimal("0.0150");
            case "TIERED" -> BigDecimal.ZERO;
            default -> new BigDecimal("2.50");
        };
        catalog.findFeeRuleByBillerId(biller.id()).ifPresentOrElse(
                old -> catalog.saveFeeRule(new FeeRuleRecord(old.id(), biller.id(), type, fee,
                        decimal(service, "minFee", type.equals("PERCENT") ? "1.00" : "0.00"))),
                () -> catalog.saveFeeRule(new FeeRuleRecord(null, biller.id(), type, fee,
                        decimal(service, "minFee", type.equals("PERCENT") ? "1.00" : "0.00"))));
    }

    private Map<String, Object> billerView(BillerRecord biller) {
        return Map.of("id", biller.id(), "code", biller.code(), "name", biller.name(),
                "active", biller.active(), "services", List.of(serviceView(biller)));
    }

    private Map<String, Object> serviceView(BillerRecord biller) {
        Map<String, Object> service = new LinkedHashMap<>();
        service.put("id", biller.id());
        service.put("serviceCode", biller.serviceType());
        service.put("name", biller.name() + " " + biller.serviceType());
        service.put("feeType", catalog.findFeeRuleByBillerId(biller.id()).map(r -> r.type()).orElse("FIXED"));
        service.put("minAmount", biller.minAmount().toPlainString());
        service.put("maxAmount", biller.maxAmount().toPlainString());
        service.put("active", biller.active());
        service.put("fields", catalog.getBillerInputFields(biller.id()).stream()
                .map(f -> Map.of("fieldName", f.fieldName(), "label", f.label(), "required", f.required())).toList());
        return service;
    }

    private BillerRecord findBiller(String code) {
        return catalog.findBillerByCode(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Biller not found: " + code));
    }

    private String protocolFor(String code) {
        return switch (code.toUpperCase()) {
            case "ELECTRO" -> "REST";
            case "AQUACO" -> "SOAP_XML";
            case "TOPUPNET" -> "ASYNC_REST";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported biller code: " + code);
        };
    }

    private String required(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null || value.toString().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, key + " is required");
        }
        return value.toString().trim();
    }

    private String string(Map<String, Object> body, String key, String fallback) {
        Object value = body.get(key);
        return value == null ? fallback : value.toString();
    }

    private BigDecimal decimal(Map<String, Object> body, String key, String fallback) {
        try {
            return new BigDecimal(string(body, key, fallback));
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid decimal for " + key);
        }
    }

    private boolean bool(Map<String, Object> body, String key, boolean fallback) {
        Object value = body.get(key);
        return value == null ? fallback : Boolean.parseBoolean(value.toString());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> maps(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(Map.class::isInstance).map(item -> (Map<String, Object>) item).toList();
    }

    private String money(Object value) {
        return value instanceof BigDecimal decimal ? decimal.setScale(2).toPlainString() : "0.00";
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page must be >=0 and size must be 1..100");
        }
    }
}
