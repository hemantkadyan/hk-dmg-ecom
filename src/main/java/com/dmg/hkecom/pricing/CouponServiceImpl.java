package com.dmg.hkecom.pricing;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.pricing.dto.CouponRequest;
import com.dmg.hkecom.pricing.dto.CouponResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
class CouponServiceImpl implements CouponService {

    private final CouponRepository couponRepository;
    private final CouponRedemptionRepository couponRedemptionRepository;

    @Override
    @Transactional
    public CouponResponse create(CouponRequest request) {
        validateWindow(request);
        String code = normalize(request.code());
        if (couponRepository.existsByCode(code)) {
            throw new ConflictException("A coupon with code '%s' already exists".formatted(code));
        }
        Coupon coupon = Coupon.builder()
                .code(code)
                .type(request.type())
                .value(request.value())
                .startsAt(request.startsAt())
                .endsAt(request.endsAt())
                .minOrderValue(request.minOrderValue())
                .globalUsageLimit(request.globalUsageLimit())
                .perCustomerUsageLimit(request.perCustomerUsageLimit())
                .active(true)
                .build();
        saveOrTranslateConflict(coupon, code);
        return toResponse(coupon);
    }

    @Override
    @Transactional
    public CouponResponse update(Long id, CouponRequest request) {
        validateWindow(request);
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Coupon", id));
        String code = normalize(request.code());
        if (couponRepository.existsByCodeAndIdNot(code, id)) {
            throw new ConflictException("A coupon with code '%s' already exists".formatted(code));
        }
        coupon.setCode(code);
        coupon.setType(request.type());
        coupon.setValue(request.value());
        coupon.setStartsAt(request.startsAt());
        coupon.setEndsAt(request.endsAt());
        coupon.setMinOrderValue(request.minOrderValue());
        coupon.setGlobalUsageLimit(request.globalUsageLimit());
        coupon.setPerCustomerUsageLimit(request.perCustomerUsageLimit());
        saveOrTranslateConflict(coupon, code);
        return toResponse(coupon);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        if (!couponRepository.existsById(id)) {
            throw NotFoundException.of("Coupon", id);
        }
        couponRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public CouponResponse get(Long id) {
        return couponRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("Coupon", id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CouponResponse> list(Pageable pageable) {
        return couponRepository.findAll(pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public AppliedCoupon validate(String code, Long customerId, BigDecimal orderSubtotal) {
        Coupon coupon = couponRepository.findByCode(normalize(code))
                .orElseThrow(() -> NotFoundException.of("Coupon", code));
        return applyRules(coupon, customerId, orderSubtotal);
    }

    @Override
    @Transactional
    public AppliedCoupon redeem(String code, Long customerId, BigDecimal orderSubtotal) {
        // Locks the coupon row so the global-usage-limit check below is serialized
        // against any other concurrent redemption of the same code.
        Coupon coupon = couponRepository.findByCodeForUpdate(normalize(code))
                .orElseThrow(() -> NotFoundException.of("Coupon", code));
        AppliedCoupon applied = applyRules(coupon, customerId, orderSubtotal);
        couponRedemptionRepository.save(CouponRedemption.builder().couponId(coupon.getId()).customerId(customerId).build());
        return applied;
    }

    private AppliedCoupon applyRules(Coupon coupon, Long customerId, BigDecimal orderSubtotal) {
        Instant now = Instant.now();
        if (!coupon.isActive() || now.isBefore(coupon.getStartsAt()) || !now.isBefore(coupon.getEndsAt())) {
            throw new BusinessRuleException("Coupon is not currently valid");
        }
        if (orderSubtotal.compareTo(coupon.getMinOrderValue()) < 0) {
            throw new BusinessRuleException("Order does not meet the minimum value for this coupon");
        }
        if (coupon.getGlobalUsageLimit() != null
                && couponRedemptionRepository.countByCouponId(coupon.getId()) >= coupon.getGlobalUsageLimit()) {
            throw new BusinessRuleException("Coupon has reached its usage limit");
        }
        if (coupon.getPerCustomerUsageLimit() != null
                && couponRedemptionRepository.countByCouponIdAndCustomerId(coupon.getId(), customerId) >= coupon.getPerCustomerUsageLimit()) {
            throw new BusinessRuleException("You have already used this coupon the maximum number of times");
        }

        BigDecimal discountAmount = switch (coupon.getType()) {
            case PERCENTAGE -> orderSubtotal.multiply(coupon.getValue()).setScale(2, RoundingMode.HALF_UP);
            case FLAT -> coupon.getValue().min(orderSubtotal).setScale(2, RoundingMode.HALF_UP);
        };
        return new AppliedCoupon(coupon.getId(), coupon.getCode(), coupon.getType(), coupon.getValue(), discountAmount);
    }

    private void validateWindow(CouponRequest request) {
        if (!request.endsAt().isAfter(request.startsAt())) {
            throw new BusinessRuleException("endsAt must be after startsAt");
        }
    }

    private void saveOrTranslateConflict(Coupon coupon, String code) {
        try {
            couponRepository.save(coupon);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A coupon with code '%s' already exists".formatted(code));
        }
    }

    private String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private CouponResponse toResponse(Coupon coupon) {
        return new CouponResponse(coupon.getId(), coupon.getCode(), coupon.getType(), coupon.getValue(),
                coupon.getStartsAt(), coupon.getEndsAt(), coupon.getMinOrderValue(),
                coupon.getGlobalUsageLimit(), coupon.getPerCustomerUsageLimit(), coupon.isActive());
    }
}
