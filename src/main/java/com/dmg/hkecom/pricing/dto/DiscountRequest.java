package com.dmg.hkecom.pricing.dto;

import com.dmg.hkecom.pricing.DiscountScope;
import com.dmg.hkecom.pricing.DiscountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public record DiscountRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull DiscountType type,
        @NotNull @DecimalMin("0.0") BigDecimal value,
        @NotNull DiscountScope scope,
        @NotNull Long scopeId,
        @NotNull Instant startsAt,
        @NotNull Instant endsAt
) {
}
