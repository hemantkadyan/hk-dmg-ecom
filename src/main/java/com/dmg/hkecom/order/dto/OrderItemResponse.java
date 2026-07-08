package com.dmg.hkecom.order.dto;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long productId,
        String productName,
        String productSku,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineDiscount,
        String appliedDiscountName,
        BigDecimal lineTax,
        BigDecimal lineTotal
) {
}
