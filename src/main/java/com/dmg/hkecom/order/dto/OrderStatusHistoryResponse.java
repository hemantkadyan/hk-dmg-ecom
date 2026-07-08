package com.dmg.hkecom.order.dto;

import com.dmg.hkecom.order.OrderStatus;

import java.time.Instant;

public record OrderStatusHistoryResponse(
        Long id,
        OrderStatus previousStatus,
        OrderStatus newStatus,
        String actorEmail,
        Instant transitionedAt
) {
}
