package com.dmg.hkecom.returns.dto;

import com.dmg.hkecom.returns.ReturnStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ReturnRequestResponse(
        Long id,
        Long orderId,
        Long customerId,
        ReturnStatus status,
        String reason,
        List<ReturnItemResponse> items,
        String decidedBy,
        Instant decidedAt,
        Instant receivedAt,
        BigDecimal refundAmount,
        Instant refundedAt,
        Instant createdAt
) {
}
