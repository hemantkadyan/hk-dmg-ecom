package com.dmg.hkecom.common.event;

import java.math.BigDecimal;

public record RefundProcessedEvent(Long paymentId, Long orderId, Long customerId, BigDecimal amount, String actorEmail) {
}
