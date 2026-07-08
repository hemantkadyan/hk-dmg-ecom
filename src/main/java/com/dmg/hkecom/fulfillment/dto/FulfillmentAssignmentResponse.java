package com.dmg.hkecom.fulfillment.dto;

import com.dmg.hkecom.fulfillment.FulfillmentStatus;

import java.time.Instant;

public record FulfillmentAssignmentResponse(Long id, Long orderId, Long warehouseId, FulfillmentStatus status, Instant createdAt) {
}
