package com.dmg.hkecom.returns.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReturnItemLine(
        @NotNull Long productId,
        @Min(1) int quantity
) {
}
