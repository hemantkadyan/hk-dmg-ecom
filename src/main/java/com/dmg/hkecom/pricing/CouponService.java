package com.dmg.hkecom.pricing;

import com.dmg.hkecom.pricing.dto.CouponRequest;
import com.dmg.hkecom.pricing.dto.CouponResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

public interface CouponService {

    CouponResponse create(CouponRequest request);

    CouponResponse update(Long id, CouponRequest request);

    void delete(Long id);

    CouponResponse get(Long id);

    Page<CouponResponse> list(Pageable pageable);

    AppliedCoupon validate(String code, Long customerId, BigDecimal orderSubtotal);

    AppliedCoupon redeem(String code, Long customerId, BigDecimal orderSubtotal);
}
