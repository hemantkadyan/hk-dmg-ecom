package com.dmg.hkecom.order;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderItemCommand(
        Long productId,
        String productName,
        String productSku,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineDiscount,
        String appliedDiscountName,
        BigDecimal lineTax,
        BigDecimal lineTotal,
        List<AllocationCommand> allocations
) {
}
