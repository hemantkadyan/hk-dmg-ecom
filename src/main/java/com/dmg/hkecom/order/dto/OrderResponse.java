package com.dmg.hkecom.order.dto;

import com.dmg.hkecom.order.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(
        Long id,
        Long customerId,
        OrderStatus status,
        String idempotencyKey,
        String shippingAddress,
        List<OrderItemResponse> items,
        BigDecimal subtotal,
        BigDecimal totalDiscount,
        BigDecimal couponDiscount,
        String appliedCouponCode,
        BigDecimal totalTax,
        BigDecimal grandTotal,
        Long paymentId,
        Instant createdAt
) {
}
