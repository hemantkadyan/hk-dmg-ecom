package com.dmg.hkecom.payment;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentGateway paymentGateway;

    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentServiceImpl(paymentRepository, paymentGateway);
    }

    @Test
    void captureApprovedTransitionsToCaptured() {
        when(paymentGateway.charge(new BigDecimal("100.00"), "4111111111111111"))
                .thenReturn(new GatewayResult(true, "TXN-123", null));

        PaymentResult result = paymentService.capture(1L, new BigDecimal("100.00"), "4111111111111111");

        assertThat(result.approved()).isTrue();
        assertThat(result.transactionRef()).isEqualTo("TXN-123");
        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository, times(2)).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(PaymentStatus.CAPTURED);
    }

    @Test
    void captureDeclinedTransitionsToFailed() {
        when(paymentGateway.charge(new BigDecimal("100.00"), SimulatedPaymentGateway.DECLINE_CARD_NUMBER))
                .thenReturn(new GatewayResult(false, null, "Card declined"));

        PaymentResult result = paymentService.capture(1L, new BigDecimal("100.00"), SimulatedPaymentGateway.DECLINE_CARD_NUMBER);

        assertThat(result.approved()).isFalse();
        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository, times(2)).save(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(captor.getValue().getTransactionRef()).isEqualTo("DECLINED");
    }

    private Payment payment(PaymentStatus status, BigDecimal amount, BigDecimal refunded) {
        return Payment.builder().id(1L).orderId(1L).amount(amount).status(status)
                .transactionRef("TXN-1").refundedAmount(refunded).build();
    }

    @Test
    void refundRejectsNonPositiveAmount() {
        assertThatThrownBy(() -> paymentService.refund(1L, BigDecimal.ZERO))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void refundRejectsUnknownPayment() {
        when(paymentRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.refund(99L, BigDecimal.TEN))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void refundRejectsPendingPayment() {
        Payment pending = payment(PaymentStatus.PENDING, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> paymentService.refund(1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void refundRejectsFailedPayment() {
        Payment failed = payment(PaymentStatus.FAILED, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(failed));

        assertThatThrownBy(() -> paymentService.refund(1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void refundRejectsAlreadyFullyRefundedPayment() {
        Payment refunded = payment(PaymentStatus.REFUNDED, new BigDecimal("100.00"), new BigDecimal("100.00"));
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(refunded));

        assertThatThrownBy(() -> paymentService.refund(1L, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void refundRejectsAmountExceedingRemainingBalance() {
        Payment captured = payment(PaymentStatus.CAPTURED, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(captured));

        assertThatThrownBy(() -> paymentService.refund(1L, new BigDecimal("150.00")))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void partialRefundTransitionsToPartiallyRefunded() {
        Payment captured = payment(PaymentStatus.CAPTURED, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(captured));

        paymentService.refund(1L, new BigDecimal("40.00"));

        assertThat(captured.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(captured.getRefundedAmount()).isEqualByComparingTo("40.00");
    }

    @Test
    void fullRefundTransitionsToRefunded() {
        Payment captured = payment(PaymentStatus.CAPTURED, new BigDecimal("100.00"), BigDecimal.ZERO);
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(captured));

        paymentService.refund(1L, new BigDecimal("100.00"));

        assertThat(captured.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void additionalPartialRefundAccumulatesToFullyRefunded() {
        Payment partiallyRefunded = payment(PaymentStatus.PARTIALLY_REFUNDED, new BigDecimal("100.00"), new BigDecimal("40.00"));
        when(paymentRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(partiallyRefunded));

        paymentService.refund(1L, new BigDecimal("60.00"));

        assertThat(partiallyRefunded.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(partiallyRefunded.getRefundedAmount()).isEqualByComparingTo("100.00");
    }
}
