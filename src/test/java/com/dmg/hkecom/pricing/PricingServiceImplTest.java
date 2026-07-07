package com.dmg.hkecom.pricing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PricingServiceImplTest {

    @Mock
    private DiscountService discountService;
    @Mock
    private TaxService taxService;
    @Mock
    private CouponService couponService;

    private PricingServiceImpl pricingService;

    @BeforeEach
    void setUp() {
        pricingService = new PricingServiceImpl(discountService, taxService, couponService);
    }

    @Test
    void pricesEmptyCartAsAllZeros() {
        PricingBreakdown breakdown = pricingService.price(List.of(), null, 1L);

        assertThat(breakdown.lines()).isEmpty();
        assertThat(breakdown.subtotal()).isEqualByComparingTo("0.00");
        assertThat(breakdown.totalDiscount()).isEqualByComparingTo("0.00");
        assertThat(breakdown.couponDiscount()).isEqualByComparingTo("0.00");
        assertThat(breakdown.totalTax()).isEqualByComparingTo("0.00");
        assertThat(breakdown.grandTotal()).isEqualByComparingTo("0.00");
        assertThat(breakdown.appliedCouponCode()).isNull();
        verify(couponService, never()).validate(any(), any(), any());
    }

    @Test
    void pricesSingleLineWithNoDiscountOrCoupon() {
        PricingLineRequest line = new PricingLineRequest(1L, 2L, new BigDecimal("50.00"), 2);
        when(discountService.resolveBestDiscount(1L, 2L, new BigDecimal("50.00"))).thenReturn(Optional.empty());
        when(taxService.calculateTax(eq(2L), eq(new BigDecimal("100.00")))).thenReturn(new BigDecimal("18.00"));

        PricingBreakdown breakdown = pricingService.price(List.of(line), null, 1L);

        assertThat(breakdown.subtotal()).isEqualByComparingTo("100.00");
        assertThat(breakdown.totalDiscount()).isEqualByComparingTo("0.00");
        assertThat(breakdown.totalTax()).isEqualByComparingTo("18.00");
        assertThat(breakdown.grandTotal()).isEqualByComparingTo("118.00");
        assertThat(breakdown.lines().get(0).appliedDiscountName()).isNull();
    }

    @Test
    void taxIsComputedOnDiscountedSubtotalNotRawSubtotal() {
        PricingLineRequest line = new PricingLineRequest(1L, 2L, new BigDecimal("100.00"), 1);
        AppliedDiscount discount = new AppliedDiscount(9L, "10% Off", DiscountType.PERCENTAGE,
                new BigDecimal("0.10"), new BigDecimal("10.00"));
        when(discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"))).thenReturn(Optional.of(discount));
        when(taxService.calculateTax(2L, new BigDecimal("90.00"))).thenReturn(new BigDecimal("16.20"));

        PricingBreakdown breakdown = pricingService.price(List.of(line), null, 1L);

        assertThat(breakdown.totalDiscount()).isEqualByComparingTo("10.00");
        assertThat(breakdown.totalTax()).isEqualByComparingTo("16.20");
        assertThat(breakdown.grandTotal()).isEqualByComparingTo("106.20");
        assertThat(breakdown.lines().get(0).appliedDiscountName()).isEqualTo("10% Off");
        verify(taxService).calculateTax(2L, new BigDecimal("90.00"));
    }

    @Test
    void appliesCouponAfterAutomaticDiscountsWithoutAffectingTax() {
        PricingLineRequest line = new PricingLineRequest(1L, 2L, new BigDecimal("100.00"), 1);
        when(discountService.resolveBestDiscount(1L, 2L, new BigDecimal("100.00"))).thenReturn(Optional.empty());
        when(taxService.calculateTax(2L, new BigDecimal("100.00"))).thenReturn(new BigDecimal("18.00"));
        AppliedCoupon coupon = new AppliedCoupon(5L, "SAVE20", DiscountType.PERCENTAGE, new BigDecimal("0.20"), new BigDecimal("20.00"));
        when(couponService.validate("SAVE20", 1L, new BigDecimal("100.00"))).thenReturn(coupon);

        PricingBreakdown breakdown = pricingService.price(List.of(line), "SAVE20", 1L);

        assertThat(breakdown.couponDiscount()).isEqualByComparingTo("20.00");
        assertThat(breakdown.appliedCouponCode()).isEqualTo("SAVE20");
        assertThat(breakdown.totalTax()).isEqualByComparingTo("18.00");
        assertThat(breakdown.grandTotal()).isEqualByComparingTo("98.00");
    }

    @Test
    void blankCouponCodeIsTreatedAsNoCoupon() {
        PricingLineRequest line = new PricingLineRequest(1L, 2L, new BigDecimal("10.00"), 1);
        when(discountService.resolveBestDiscount(1L, 2L, new BigDecimal("10.00"))).thenReturn(Optional.empty());
        when(taxService.calculateTax(2L, new BigDecimal("10.00"))).thenReturn(BigDecimal.ZERO);

        PricingBreakdown breakdown = pricingService.price(List.of(line), "   ", 1L);

        assertThat(breakdown.appliedCouponCode()).isNull();
        assertThat(breakdown.couponDiscount()).isEqualByComparingTo("0.00");
        verify(couponService, never()).validate(any(), any(), any());
    }

    @Test
    void aggregatesMultipleLinesWithMixedDiscountsAndRounding() {
        PricingLineRequest lineA = new PricingLineRequest(1L, 10L, new BigDecimal("33.33"), 3);
        PricingLineRequest lineB = new PricingLineRequest(2L, 20L, new BigDecimal("19.99"), 1);

        AppliedDiscount discountA = new AppliedDiscount(1L, "Flat 5", DiscountType.FLAT, new BigDecimal("5.00"), new BigDecimal("5.00"));
        when(discountService.resolveBestDiscount(1L, 10L, new BigDecimal("33.33"))).thenReturn(Optional.of(discountA));
        when(discountService.resolveBestDiscount(2L, 20L, new BigDecimal("19.99"))).thenReturn(Optional.empty());

        // lineA subtotal = 33.33 * 3 = 99.99; discount = 5.00 * 3 = 15.00; afterDiscount = 84.99
        when(taxService.calculateTax(10L, new BigDecimal("84.99"))).thenReturn(new BigDecimal("15.30"));
        // lineB subtotal = 19.99; no discount; afterDiscount = 19.99
        when(taxService.calculateTax(20L, new BigDecimal("19.99"))).thenReturn(new BigDecimal("3.60"));

        PricingBreakdown breakdown = pricingService.price(List.of(lineA, lineB), null, 1L);

        assertThat(breakdown.subtotal()).isEqualByComparingTo("119.98");
        assertThat(breakdown.totalDiscount()).isEqualByComparingTo("15.00");
        assertThat(breakdown.totalTax()).isEqualByComparingTo("18.90");
        assertThat(breakdown.grandTotal()).isEqualByComparingTo("123.88");
        assertThat(breakdown.lines()).hasSize(2);
    }
}
