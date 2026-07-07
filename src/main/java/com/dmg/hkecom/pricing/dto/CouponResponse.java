package com.dmg.hkecom.pricing.dto;

import com.dmg.hkecom.pricing.DiscountType;

import java.math.BigDecimal;
import java.time.Instant;

public record CouponResponse(
        Long id,
        String code,
        DiscountType type,
        BigDecimal value,
        Instant startsAt,
        Instant endsAt,
        BigDecimal minOrderValue,
        Integer globalUsageLimit,
        Integer perCustomerUsageLimit,
        boolean active
) {
}
