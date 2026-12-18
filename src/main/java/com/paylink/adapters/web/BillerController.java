package com.paylink.adapters.web;

import com.paylink.adapters.persistence.CatalogAndFeesPersistenceAdapter;
import com.paylink.adapters.persistence.entity.BillerInputFieldRecord;
import com.paylink.adapters.persistence.entity.BillerRecord;
import com.paylink.adapters.web.dto.BillerDto;
import com.paylink.adapters.web.dto.BillerInputFieldDto;
import com.paylink.adapters.web.dto.BillerServiceDto;
import com.paylink.adapters.web.exception.ResourceNotFoundException;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the OpenAPI Biller Catalog endpoints:
 * - GET /api/billers
 * - GET /api/billers/{code}/services/{serviceCode}/fields
 */
@RestController
@RequestMapping("/api/billers")
public class BillerController {

    private final CatalogAndFeesPersistenceAdapter catalogAdapter;

    public BillerController(CatalogAndFeesPersistenceAdapter catalogAdapter) {
        this.catalogAdapter = catalogAdapter;
    }

    @GetMapping
    public ResponseEntity<List<BillerDto>> listBillers(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        List<BillerRecord> billers = catalogAdapter.listBillers(includeInactive);
        List<BillerDto> response = billers.stream()
                .map(b -> toBillerDto(b, catalogAdapter.getBillerInputFields(b.id())))
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{code}/services/{serviceCode}/fields")
    public ResponseEntity<List<BillerInputFieldDto>> getBillerServiceFields(
            @PathVariable String code,
            @PathVariable String serviceCode) {
        BillerRecord biller = catalogAdapter.findBillerByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("Biller not found: " + code));
        List<BillerInputFieldDto> fields = catalogAdapter.getBillerInputFields(biller.id()).stream()
                .map(f -> new BillerInputFieldDto(f.fieldName(), f.label(), f.required()))
                .toList();
        return ResponseEntity.ok(fields);
    }

    private BillerDto toBillerDto(BillerRecord b, List<BillerInputFieldRecord> inputFields) {
        List<BillerInputFieldDto> fieldDtos = inputFields.stream()
                .map(f -> new BillerInputFieldDto(f.fieldName(), f.label(), f.required()))
                .toList();
        String feeType = "TOPUPNET".equalsIgnoreCase(b.code()) ? "PERCENT" : "FIXED";
        BillerServiceDto service = new BillerServiceDto(
                b.id(),
                b.serviceType(),
                b.name() + " " + b.serviceType(),
                feeType,
                b.minAmount().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                b.maxAmount().setScale(2, RoundingMode.HALF_UP).toPlainString(),
                b.active(),
                fieldDtos);
        return new BillerDto(b.id(), b.code(), b.name(), b.active(), List.of(service));
    }
}
