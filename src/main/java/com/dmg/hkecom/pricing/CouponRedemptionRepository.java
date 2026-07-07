package com.dmg.hkecom.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, Long> {

    long countByCouponId(Long couponId);

    long countByCouponIdAndCustomerId(Long couponId, Long customerId);
}
