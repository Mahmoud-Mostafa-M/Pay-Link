package com.paylink.adapters.web.dto;

import java.util.List;

public record BillerServiceDto(
        Long id,
        String serviceCode,
        String name,
        String feeType,
        String minAmount,
        String maxAmount,
        boolean active,
        List<BillerInputFieldDto> fields) {
}
