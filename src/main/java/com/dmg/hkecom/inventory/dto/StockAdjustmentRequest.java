package com.dmg.hkecom.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record StockAdjustmentRequest(
        @NotNull Integer quantityChange,
        @NotBlank String reason
) {
}
