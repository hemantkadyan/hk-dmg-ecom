package com.dmg.hkecom.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedPaymentGatewayTest {

    private final SimulatedPaymentGateway gateway = new SimulatedPaymentGateway();

    @Test
    void approvesRegularCardNumbers() {
        GatewayResult result = gateway.charge(new BigDecimal("50.00"), "4111111111111111");

        assertThat(result.approved()).isTrue();
        assertThat(result.transactionRef()).startsWith("TXN-");
        assertThat(result.declineReason()).isNull();
    }

    @Test
    void declinesTheMagicCardNumber() {
        GatewayResult result = gateway.charge(new BigDecimal("50.00"), SimulatedPaymentGateway.DECLINE_CARD_NUMBER);

        assertThat(result.approved()).isFalse();
        assertThat(result.transactionRef()).isNull();
        assertThat(result.declineReason()).isEqualTo("Card declined");
    }
}
