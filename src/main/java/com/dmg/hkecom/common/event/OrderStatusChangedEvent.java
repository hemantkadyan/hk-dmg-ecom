package com.dmg.hkecom.common.event;

import com.dmg.hkecom.order.OrderStatus;

public record OrderStatusChangedEvent(Long orderId, Long customerId, OrderStatus previousStatus,
                                       OrderStatus newStatus, String actorEmail) {
}
