package com.dmg.hkecom.cart.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(
        Long cartId,
        List<CartItemResponse> items,
        BigDecimal subtotal,
        BigDecimal totalDiscount,
        BigDecimal totalTax,
        String appliedCouponCode,
        BigDecimal couponDiscount,
        BigDecimal grandTotal
) {
}
