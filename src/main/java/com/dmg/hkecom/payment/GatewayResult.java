package com.dmg.hkecom.payment;

public record GatewayResult(boolean approved, String transactionRef, String declineReason) {
}
