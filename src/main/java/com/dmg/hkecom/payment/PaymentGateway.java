package com.dmg.hkecom.payment;

import java.math.BigDecimal;

public interface PaymentGateway {

    GatewayResult charge(BigDecimal amount, String cardNumber);
}
