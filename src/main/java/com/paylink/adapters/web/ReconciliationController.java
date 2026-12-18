package com.paylink.adapters.web;

import com.paylink.adapters.persistence.NotificationAndReconciliationPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.persistence.entity.ReconciliationDifferenceRecord;
import com.paylink.adapters.persistence.entity.SettlementFileRecord;
import com.paylink.adapters.persistence.entity.SettlementRecord;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import com.paylink.application.PaymentService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Settlement-file ingestion and support review APIs. */
@RestController
@RequestMapping("/api/reconciliation")
public class ReconciliationController {
    private final JdbcTemplate jdbc;
    private final NotificationAndReconciliationPersistenceAdapter persistence;
    private final PaymentService payments;

    public ReconciliationController(
            JdbcTemplate jdbc,
            NotificationAndReconciliationPersistenceAdapter persistence,
            PaymentService payments) {
        this.jdbc = jdbc;
        this.persistence = persistence;
        this.payments = payments;
    }

    @PostMapping("/settlement-files")
    @Transactional
    public Map<String, Object> upload(
            @RequestParam String billerCode,
            @RequestParam LocalDate fileDate,
            @RequestParam("file") MultipartFile file) {
        BillerRecord biller = jdbc.query(
                "SELECT id, code, name, service_type, protocol, min_amount, max_amount, active "
                        + "FROM catalog.billers WHERE UPPER(code)=UPPER(?)",
                rs -> rs.next() ? new BillerRecord(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
                        rs.getString("service_type"), rs.getString("protocol"), rs.getBigDecimal("min_amount"),
                        rs.getBigDecimal("max_amount"), rs.getBoolean("active")) : null,
                billerCode);
            if (biller == null) {
                throw new ResourceNotFoundException("Biller not found: " + billerCode);
            }
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Settlement file is empty");
        }
        SettlementFileRecord savedFile = persistence.saveSettlementFile(new SettlementFileRecord(
            null, biller.id(), fileDate,
            file.getOriginalFilename() == null ? "settlement.csv" : file.getOriginalFilename(),
                "PROCESSING"));
        int matched = 0;
        int count = 0;
        List<Map<String, Object>> diffs = new ArrayList<>();
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(file.getInputStream(),
                java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.toLowerCase().startsWith("reference,")) {
                    continue;
                }
                String[] columns = line.split(",", 3);
                if (columns.length != 3) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Each CSV row must be reference,amount,status");
                }
                String reference = columns[0].trim();
                BigDecimal amount;
                try {
                    amount = new BigDecimal(columns[1].trim());
                } catch (NumberFormatException ex) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid settlement amount");
                }
                String status = columns[2].trim().toUpperCase();
                SettlementRecord record = persistence.saveSettlementRecord(
                        new SettlementRecord(null, savedFile.id(), reference, amount, status));
                count++;
                List<Map<String, Object>> found = jdbc.queryForList(
                        "SELECT id, total_amount, state FROM payments.payments WHERE reference=? AND biller_id=?",
                        reference, biller.id());
                String kind = null;
                Long paymentId = null;
                if (found.isEmpty()) {
                    kind = "MISSING";
                } else {
                    Map<String, Object> payment = found.getFirst();
                    paymentId = ((Number) payment.get("id")).longValue();
                    boolean amountMatches = amount.compareTo((BigDecimal) payment.get("total_amount")) == 0;
                    String paymentState = String.valueOf(payment.get("state"));
                    boolean settlementSuccess = List.of("SUCCESS", "COMPLETED", "PAID").contains(status);
                    boolean stateMatches = settlementSuccess == "COMPLETED".equals(paymentState);
                    if (!amountMatches) {
                        kind = "AMOUNT_MISMATCH";
                    } else if (!stateMatches) {
                        kind = "STATUS_MISMATCH";
                    } else {
                        matched++;
                    }
                }
                if (kind != null) {
                    ReconciliationDifferenceRecord diff = persistence.saveReconciliationDifference(
                            new ReconciliationDifferenceRecord(null, savedFile.id(), paymentId, null, kind, "OPEN"));
                    diffs.add(differenceView(diff, reference));
                }
            }
        } catch (java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read settlement file", ex);
        }
        jdbc.update("UPDATE reconciliation.settlement_files SET status='PROCESSED' WHERE id=?", savedFile.id());
        return Map.of("id", savedFile.id(), "billerCode", biller.code(), "fileDate", fileDate,
                "recordsInFile", count, "matched", matched, "differences", diffs);
    }

    @GetMapping("/reports")
    public List<Map<String, Object>> reports(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) String billerCode) {
        StringBuilder sql = new StringBuilder("SELECT f.id, b.code AS biller_code, f.file_date, "
                + "COUNT(r.id) AS records_in_file, f.status FROM reconciliation.settlement_files f "
                + "JOIN catalog.billers b ON b.id=f.biller_id LEFT JOIN reconciliation.settlement_records r "
                + "ON r.file_id=f.id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (date != null) {
            sql.append(" AND f.file_date=?");
            args.add(date);
        }
        if (billerCode != null && !billerCode.isBlank()) {
            sql.append(" AND UPPER(b.code)=UPPER(?)");
            args.add(billerCode);
        }
        sql.append(" GROUP BY f.id, b.code, f.file_date, f.status ORDER BY f.file_date DESC, f.id DESC");
        List<Map<String, Object>> reports = jdbc.queryForList(sql.toString(), args.toArray());
        for (Map<String, Object> report : reports) {
            long fileId = ((Number) report.get("id")).longValue();
            report.put("differences", differencesForFile(fileId));
            report.put("matched", ((Number) report.get("records_in_file")).intValue()
                    - differencesForFile(fileId).size());
        }
        return reports;
    }

    @GetMapping("/differences")
    public List<Map<String, Object>> differences(@RequestParam(required = false) String reviewStatus) {
        String sql = "SELECT d.*, p.reference FROM reconciliation.reconciliation_differences d "
                + "LEFT JOIN payments.payments p ON p.id=d.payment_id WHERE (? IS NULL OR d.review_status=?) "
                + "ORDER BY d.id DESC";
        return jdbc.queryForList(sql, reviewStatus, reviewStatus).stream()
                .map(row -> differenceView(row)).toList();
    }

    @PostMapping("/differences/{id}/review")
    @Transactional
    public Map<String, Object> review(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        ReconciliationDifferenceRecord diff = jdbc.query(
                "SELECT id, file_id, payment_id, reviewed_by, difference_type, review_status "
                        + "FROM reconciliation.reconciliation_differences WHERE id=?",
                rs -> rs.next() ? new ReconciliationDifferenceRecord(rs.getLong("id"), rs.getLong("file_id"),
                        (Long) rs.getObject("payment_id"), (Long) rs.getObject("reviewed_by"),
                        rs.getString("difference_type"), rs.getString("review_status")) : null,
                id);
        if (diff == null) {
            throw new ResourceNotFoundException("Difference not found: " + id);
        }
        Object reviewer = body.get("reviewedBy");
        if (reviewer == null || body.get("note") == null || body.get("note").toString().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reviewedBy and note are required");
        }
        Object targetState = body.get("resolvePaymentState");
        if (targetState != null && diff.paymentId() != null) {
            String reference = jdbc.queryForObject("SELECT reference FROM payments.payments WHERE id=?", String.class,
                    diff.paymentId());
            payments.resolveFromReconciliation(reference, targetState.toString());
        }
        jdbc.update("UPDATE reconciliation.reconciliation_differences SET review_status='REVIEWED', reviewed_by=? "
                        + "WHERE id=?", Long.valueOf(reviewer.toString()), id);
        persistence.writeAuditLog(Long.valueOf(reviewer.toString()), "REVIEW_RECONCILIATION_DIFFERENCE",
                "RECONCILIATION_DIFFERENCE", id, "OPEN", "REVIEWED", body.get("note").toString());
        return jdbc.queryForList("SELECT d.*, p.reference FROM reconciliation.reconciliation_differences d "
                + "LEFT JOIN payments.payments p ON p.id=d.payment_id WHERE d.id=?", id).stream()
                .findFirst().map(this::differenceView).orElseThrow();
    }

    private List<Map<String, Object>> differencesForFile(Long fileId) {
        return jdbc.queryForList("SELECT d.*, p.reference FROM reconciliation.reconciliation_differences d "
                + "LEFT JOIN payments.payments p ON p.id=d.payment_id WHERE d.file_id=? ORDER BY d.id", fileId)
                .stream().map(this::differenceView).toList();
    }

    private Map<String, Object> differenceView(ReconciliationDifferenceRecord diff, String reference) {
        return Map.of("id", diff.id(), "paymentReference", reference == null ? "" : reference,
                "differenceType", diff.differenceType(), "reviewStatus", diff.reviewStatus());
    }

    private Map<String, Object> differenceView(Map<String, Object> row) {
        Map<String, Object> view = new java.util.LinkedHashMap<>();
        view.put("id", row.get("id"));
        view.put("paymentReference", row.getOrDefault("reference", ""));
        view.put("differenceType", row.get("difference_type"));
        view.put("reviewStatus", row.get("review_status"));
        view.put("reviewedBy", row.get("reviewed_by"));
        return view;
    }
}
