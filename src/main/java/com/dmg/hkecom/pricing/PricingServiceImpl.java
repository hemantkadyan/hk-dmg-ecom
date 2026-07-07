package com.dmg.hkecom.pricing;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
class PricingServiceImpl implements PricingService {

    private final DiscountService discountService;
    private final TaxService taxService;
    private final CouponService couponService;

    @Override
    @Transactional(readOnly = true)
    public PricingBreakdown price(List<PricingLineRequest> lines, String couponCode, Long customerId) {
        List<PricingLineResult> lineResults = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalDiscount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalTax = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (PricingLineRequest line : lines) {
            BigDecimal lineSubtotal = line.unitPrice().multiply(BigDecimal.valueOf(line.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);

            Optional<AppliedDiscount> discount = discountService.resolveBestDiscount(
                    line.productId(), line.categoryId(), line.unitPrice());
            BigDecimal lineDiscount = discount
                    .map(d -> d.discountAmount().multiply(BigDecimal.valueOf(line.quantity())).setScale(2, RoundingMode.HALF_UP))
                    .orElse(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

            BigDecimal lineAfterDiscount = lineSubtotal.subtract(lineDiscount);
            BigDecimal lineTax = taxService.calculateTax(line.categoryId(), lineAfterDiscount);
            BigDecimal lineTotal = lineAfterDiscount.add(lineTax);

            lineResults.add(new PricingLineResult(line.productId(), line.unitPrice(), line.quantity(), lineSubtotal,
                    lineDiscount, discount.map(AppliedDiscount::name).orElse(null), lineTax, lineTotal));

            subtotal = subtotal.add(lineSubtotal);
            totalDiscount = totalDiscount.add(lineDiscount);
            totalTax = totalTax.add(lineTax);
        }

        BigDecimal subtotalAfterAutoDiscount = subtotal.subtract(totalDiscount);

        BigDecimal couponDiscount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        String appliedCouponCode = null;
        if (couponCode != null && !couponCode.isBlank()) {
            AppliedCoupon coupon = couponService.validate(couponCode, customerId, subtotalAfterAutoDiscount);
            couponDiscount = coupon.discountAmount();
            appliedCouponCode = coupon.code();
        }

        BigDecimal grandTotal = subtotalAfterAutoDiscount.add(totalTax).subtract(couponDiscount);

        return new PricingBreakdown(lineResults, subtotal, totalDiscount, couponDiscount, appliedCouponCode, totalTax, grandTotal);
    }
}
