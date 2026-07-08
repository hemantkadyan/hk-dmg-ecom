package com.dmg.hkecom.payment;

import java.math.BigDecimal;

public interface PaymentService {

    PaymentResult capture(Long orderId, BigDecimal amount, String cardNumber);

    void refund(Long paymentId, BigDecimal amount);
}
