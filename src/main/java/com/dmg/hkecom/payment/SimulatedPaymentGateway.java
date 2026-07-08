package com.dmg.hkecom.payment;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Deterministic mock gateway: a designated magic card number always declines so
 * failure paths are demonstrable and testable without a real payment integration.
 */
@Component
public class SimulatedPaymentGateway implements PaymentGateway {

    public static final String DECLINE_CARD_NUMBER = "4000000000000002";

    @Override
    public GatewayResult charge(BigDecimal amount, String cardNumber) {
        if (DECLINE_CARD_NUMBER.equals(cardNumber)) {
            return new GatewayResult(false, null, "Card declined");
        }
        return new GatewayResult(true, "TXN-" + UUID.randomUUID(), null);
    }
}
