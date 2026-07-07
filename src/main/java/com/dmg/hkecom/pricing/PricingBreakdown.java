package com.dmg.hkecom.pricing;

import java.math.BigDecimal;
import java.util.List;

public record PricingBreakdown(
        List<PricingLineResult> lines,
        BigDecimal subtotal,
        BigDecimal totalDiscount,
        BigDecimal couponDiscount,
        String appliedCouponCode,
        BigDecimal totalTax,
        BigDecimal grandTotal
) {
}
