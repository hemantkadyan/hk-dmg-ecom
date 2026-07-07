package com.dmg.hkecom.pricing;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.CouponRequest;
import com.dmg.hkecom.pricing.dto.CouponResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CouponServiceImplTest {

    @Mock
    private CouponRepository couponRepository;
    @Mock
    private CouponRedemptionRepository couponRedemptionRepository;

    private CouponServiceImpl couponService;

    private final Instant past = Instant.now().minus(10, ChronoUnit.DAYS);
    private final Instant future = Instant.now().plus(10, ChronoUnit.DAYS);

    @BeforeEach
    void setUp() {
        couponService = new CouponServiceImpl(couponRepository, couponRedemptionRepository);
    }

    private Coupon coupon(Long id, String code, DiscountType type, BigDecimal value, BigDecimal minOrderValue,
                           Integer globalLimit, Integer perCustomerLimit, boolean active, Instant starts, Instant ends) {
        return Coupon.builder().id(id).code(code).type(type).value(value).minOrderValue(minOrderValue)
                .globalUsageLimit(globalLimit).perCustomerUsageLimit(perCustomerLimit).active(active)
                .startsAt(starts).endsAt(ends).build();
    }

    @Test
    void createsCouponWithNormalizedCode() {
        CouponRequest request = new CouponRequest("save10", DiscountType.PERCENTAGE, new BigDecimal("0.10"),
                past, future, BigDecimal.ZERO, null, null);
        when(couponRepository.existsByCode("SAVE10")).thenReturn(false);

        CouponResponse response = couponService.create(request);

        assertThat(response.code()).isEqualTo("SAVE10");
    }

    @Test
    void createRejectsEndsAtBeforeStartsAt() {
        CouponRequest request = new CouponRequest("BAD", DiscountType.FLAT, BigDecimal.TEN,
                future, past, BigDecimal.ZERO, null, null);

        assertThatThrownBy(() -> couponService.create(request))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void createRejectsDuplicateCode() {
        CouponRequest request = new CouponRequest("SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"),
                past, future, BigDecimal.ZERO, null, null);
        when(couponRepository.existsByCode("SAVE10")).thenReturn(true);

        assertThatThrownBy(() -> couponService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createTranslatesConcurrentDuplicateSaveIntoConflict() {
        CouponRequest request = new CouponRequest("SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"),
                past, future, BigDecimal.ZERO, null, null);
        when(couponRepository.existsByCode("SAVE10")).thenReturn(false);
        when(couponRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> couponService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatesCoupon() {
        Coupon existing = coupon(1L, "OLD", DiscountType.FLAT, BigDecimal.TEN, BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(couponRepository.existsByCodeAndIdNot("NEW", 1L)).thenReturn(false);
        CouponRequest request = new CouponRequest("new", DiscountType.FLAT, BigDecimal.ONE, past, future, BigDecimal.ZERO, null, null);

        CouponResponse response = couponService.update(1L, request);

        assertThat(response.code()).isEqualTo("NEW");
    }

    @Test
    void updateRejectsUnknownCoupon() {
        when(couponRepository.findById(99L)).thenReturn(Optional.empty());
        CouponRequest request = new CouponRequest("X", DiscountType.FLAT, BigDecimal.ONE, past, future, BigDecimal.ZERO, null, null);

        assertThatThrownBy(() -> couponService.update(99L, request))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsDuplicateCodeExcludingSelf() {
        Coupon existing = coupon(1L, "OLD", DiscountType.FLAT, BigDecimal.TEN, BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(couponRepository.existsByCodeAndIdNot("TAKEN", 1L)).thenReturn(true);
        CouponRequest request = new CouponRequest("taken", DiscountType.FLAT, BigDecimal.ONE, past, future, BigDecimal.ZERO, null, null);

        assertThatThrownBy(() -> couponService.update(1L, request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deletesCoupon() {
        when(couponRepository.existsById(1L)).thenReturn(true);

        couponService.delete(1L);

        verify(couponRepository).deleteById(1L);
    }

    @Test
    void deleteRejectsUnknownCoupon() {
        when(couponRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> couponService.delete(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getReturnsCouponResponse() {
        Coupon existing = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findById(1L)).thenReturn(Optional.of(existing));

        CouponResponse response = couponService.get(1L);

        assertThat(response.code()).isEqualTo("SAVE10");
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(couponRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> couponService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listMapsPageOfEntitiesToResponses() {
        Coupon existing = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true, past, future);
        Pageable pageable = PageRequest.of(0, 10);
        Page<Coupon> page = new PageImpl<>(List.of(existing), pageable, 1);
        when(couponRepository.findAll(pageable)).thenReturn(page);

        Page<CouponResponse> result = couponService.list(pageable);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void validateRejectsUnknownCode() {
        when(couponRepository.findByCode("GHOST")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> couponService.validate("ghost", 1L, BigDecimal.TEN))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void validateRejectsInactiveCoupon() {
        Coupon inactive = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, false, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> couponService.validate("SAVE10", 1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateRejectsExpiredCoupon() {
        Coupon expired = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true,
                past.minus(5, ChronoUnit.DAYS), past);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> couponService.validate("SAVE10", 1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateRejectsNotYetStartedCoupon() {
        Coupon notStarted = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true,
                future, future.plus(5, ChronoUnit.DAYS));
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(notStarted));

        assertThatThrownBy(() -> couponService.validate("SAVE10", 1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateRejectsBelowMinimumOrderValue() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), new BigDecimal("100.00"), null, null, true, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(coupon));

        assertThatThrownBy(() -> couponService.validate("SAVE10", 1L, new BigDecimal("50.00")))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateRejectsWhenGlobalUsageLimitExhausted() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, 5, null, true, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(coupon));
        when(couponRedemptionRepository.countByCouponId(1L)).thenReturn(5L);

        assertThatThrownBy(() -> couponService.validate("SAVE10", 1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateRejectsWhenPerCustomerUsageLimitExhausted() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, 1, true, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(coupon));
        when(couponRedemptionRepository.countByCouponIdAndCustomerId(1L, 42L)).thenReturn(1L);

        assertThatThrownBy(() -> couponService.validate("SAVE10", 42L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validateSucceedsWhenPerCustomerUsageLimitSetButNotYetExhausted() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, 3, true, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(coupon));
        when(couponRedemptionRepository.countByCouponIdAndCustomerId(1L, 42L)).thenReturn(1L);

        AppliedCoupon applied = couponService.validate("SAVE10", 42L, new BigDecimal("100.00"));

        assertThat(applied.discountAmount()).isEqualByComparingTo("10.00");
    }

    @Test
    void validateSucceedsWithPercentageDiscount() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findByCode("SAVE10")).thenReturn(Optional.of(coupon));

        AppliedCoupon applied = couponService.validate("SAVE10", 1L, new BigDecimal("100.00"));

        assertThat(applied.discountAmount()).isEqualByComparingTo("10.00");
    }

    @Test
    void validateClampsFlatDiscountAtOrderSubtotal() {
        Coupon coupon = coupon(1L, "FLAT500", DiscountType.FLAT, new BigDecimal("500.00"), BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findByCode("FLAT500")).thenReturn(Optional.of(coupon));

        AppliedCoupon applied = couponService.validate("FLAT500", 1L, new BigDecimal("50.00"));

        assertThat(applied.discountAmount()).isEqualByComparingTo("50.00");
    }

    @Test
    void redeemLocksCouponAndRecordsRedemption() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, null, null, true, past, future);
        when(couponRepository.findByCodeForUpdate("SAVE10")).thenReturn(Optional.of(coupon));

        AppliedCoupon applied = couponService.redeem("SAVE10", 7L, new BigDecimal("100.00"));

        assertThat(applied.discountAmount()).isEqualByComparingTo("10.00");
        ArgumentCaptor<CouponRedemption> captor = ArgumentCaptor.forClass(CouponRedemption.class);
        verify(couponRedemptionRepository).save(captor.capture());
        assertThat(captor.getValue().getCouponId()).isEqualTo(1L);
        assertThat(captor.getValue().getCustomerId()).isEqualTo(7L);
    }

    @Test
    void redeemRejectsUnknownCodeWithoutRecordingRedemption() {
        when(couponRepository.findByCodeForUpdate("GHOST")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> couponService.redeem("ghost", 1L, BigDecimal.TEN))
                .isInstanceOf(NotFoundException.class);

        verify(couponRedemptionRepository, never()).save(any());
    }

    @Test
    void redeemRejectsWhenGlobalUsageLimitExhaustedWithoutRecordingRedemption() {
        Coupon coupon = coupon(1L, "SAVE10", DiscountType.PERCENTAGE, new BigDecimal("0.10"), BigDecimal.ZERO, 2, null, true, past, future);
        when(couponRepository.findByCodeForUpdate("SAVE10")).thenReturn(Optional.of(coupon));
        when(couponRedemptionRepository.countByCouponId(1L)).thenReturn(2L);

        assertThatThrownBy(() -> couponService.redeem("SAVE10", 1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);

        verify(couponRedemptionRepository, never()).save(any());
    }
}
