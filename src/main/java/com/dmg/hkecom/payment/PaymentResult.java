package com.dmg.hkecom.payment;

public record PaymentResult(Long paymentId, boolean approved, String transactionRef) {
}
