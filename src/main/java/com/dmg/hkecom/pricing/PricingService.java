package com.dmg.hkecom.pricing;

import java.util.List;

public interface PricingService {

    /**
     * @param couponCode nullable — pass null/blank to price without a coupon
     * @param customerId required only when couponCode is present (per-customer usage checks)
     */
    PricingBreakdown price(List<PricingLineRequest> lines, String couponCode, Long customerId);
}
