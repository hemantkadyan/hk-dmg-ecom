package com.dmg.hkecom.order;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderCommand(
        Long customerId,
        String customerEmail,
        String idempotencyKey,
        String shippingAddress,
        List<CreateOrderItemCommand> items,
        BigDecimal subtotal,
        BigDecimal totalDiscount,
        BigDecimal couponDiscount,
        String appliedCouponCode,
        BigDecimal totalTax,
        BigDecimal grandTotal
) {
}
