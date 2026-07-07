package com.dmg.hkecom.pricing;

import java.math.BigDecimal;

public record AppliedDiscount(Long discountId, String name, DiscountType type, BigDecimal value, BigDecimal discountAmount) {
}
