package com.dmg.hkecom.common.event;

import java.math.BigDecimal;

public record OrderPlacedEvent(Long orderId, Long customerId, String customerEmail, BigDecimal totalAmount) {
}
