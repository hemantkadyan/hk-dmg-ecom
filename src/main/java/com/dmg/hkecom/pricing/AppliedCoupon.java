package com.dmg.hkecom.pricing;

import java.math.BigDecimal;

public record AppliedCoupon(Long couponId, String code, DiscountType type, BigDecimal value, BigDecimal discountAmount) {
}
