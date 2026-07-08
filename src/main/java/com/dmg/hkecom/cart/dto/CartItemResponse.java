package com.dmg.hkecom.cart.dto;

import com.dmg.hkecom.cart.CartLineFlag;

import java.math.BigDecimal;
import java.util.List;

public record CartItemResponse(
        Long productId,
        Long categoryId,
        String productName,
        String productSku,
        int quantity,
        BigDecimal priceAtAdd,
        BigDecimal currentUnitPrice,
        BigDecimal lineSubtotal,
        BigDecimal lineDiscount,
        String appliedDiscountName,
        BigDecimal lineTax,
        BigDecimal lineTotal,
        List<CartLineFlag> flags
) {
}
