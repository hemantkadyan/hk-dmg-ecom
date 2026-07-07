package com.dmg.hkecom.pricing.dto;

import com.dmg.hkecom.pricing.DiscountType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public record CouponRequest(
        @NotBlank @Size(max = 50) String code,
        @NotNull DiscountType type,
        @NotNull @DecimalMin("0.0") BigDecimal value,
        @NotNull Instant startsAt,
        @NotNull Instant endsAt,
        @NotNull @DecimalMin("0.0") BigDecimal minOrderValue,
        @Positive Integer globalUsageLimit,
        @Positive Integer perCustomerUsageLimit
) {
}
