package com.dmg.hkecom.checkout;

import com.dmg.hkecom.order.dto.OrderResponse;

public interface OrderCancellationService {

    OrderResponse cancel(Long orderId, String actorEmail);
}
