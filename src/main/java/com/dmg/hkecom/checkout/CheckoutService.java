package com.dmg.hkecom.checkout;

import com.dmg.hkecom.checkout.dto.CheckoutRequest;
import com.dmg.hkecom.order.dto.OrderResponse;

public interface CheckoutService {

    OrderResponse checkout(Long customerId, CheckoutRequest request, String idempotencyKey);
}
