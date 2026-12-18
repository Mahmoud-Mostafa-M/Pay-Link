package com.paylink.adapters.web.dto;

import java.util.List;

public record BillerDto(
        Long id,
        String code,
        String name,
        boolean active,
        List<BillerServiceDto> services) {
}
