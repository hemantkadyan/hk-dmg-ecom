package com.dmg.hkecom.pricing;

import java.math.BigDecimal;

/**
 * Pre-resolved product/category/price info — the pricing engine never looks these up
 * itself (avoids a dependency on Catalog); the caller (Cart, Checkout) already has them.
 */
public record PricingLineRequest(Long productId, Long categoryId, BigDecimal unitPrice, int quantity) {
}
