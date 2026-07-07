package com.dmg.hkecom.pricing;

import java.math.BigDecimal;

public record PricingLineResult(
        Long productId,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal lineSubtotal,
        BigDecimal discountAmount,
        String appliedDiscountName,
        BigDecimal taxAmount,
        BigDecimal lineTotal
) {
}
