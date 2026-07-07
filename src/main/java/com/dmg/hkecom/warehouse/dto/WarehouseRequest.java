package com.dmg.hkecom.warehouse.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WarehouseRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 500) String address
) {
}
