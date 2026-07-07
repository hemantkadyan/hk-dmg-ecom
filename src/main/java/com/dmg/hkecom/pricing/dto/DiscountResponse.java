package com.dmg.hkecom.pricing.dto;

import com.dmg.hkecom.pricing.DiscountScope;
import com.dmg.hkecom.pricing.DiscountType;

import java.math.BigDecimal;
import java.time.Instant;

public record DiscountResponse(
        Long id,
        String name,
        DiscountType type,
        BigDecimal value,
        DiscountScope scope,
        Long scopeId,
        Instant startsAt,
        Instant endsAt,
        boolean active
) {
}
