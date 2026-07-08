package com.dmg.hkecom.payment;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Set;

@Service
@RequiredArgsConstructor
class PaymentServiceImpl implements PaymentService {

    private static final Set<PaymentStatus> REFUNDABLE_STATUSES = Set.of(PaymentStatus.CAPTURED, PaymentStatus.PARTIALLY_REFUNDED);

    private final PaymentRepository paymentRepository;
    private final PaymentGateway paymentGateway;

    @Override
    @Transactional
    public PaymentResult capture(Long orderId, BigDecimal amount, String cardNumber) {
        Payment payment = Payment.builder()
                .orderId(orderId)
                .amount(amount)
                .status(PaymentStatus.PENDING)
                .transactionRef("PENDING")
                .refundedAmount(BigDecimal.ZERO)
                .build();
        paymentRepository.save(payment);

        GatewayResult result = paymentGateway.charge(amount, cardNumber);
        if (result.approved()) {
            payment.setStatus(PaymentStatus.CAPTURED);
            payment.setTransactionRef(result.transactionRef());
        } else {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setTransactionRef("DECLINED");
        }
        paymentRepository.save(payment);
        return new PaymentResult(payment.getId(), result.approved(), payment.getTransactionRef());
    }

    @Override
    @Transactional
    public void refund(Long paymentId, BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new BusinessRuleException("Refund amount must be positive");
        }
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> NotFoundException.of("Payment", paymentId));
        if (!REFUNDABLE_STATUSES.contains(payment.getStatus())) {
            throw new BusinessRuleException("Payment cannot be refunded in its current state: " + payment.getStatus());
        }
        BigDecimal newRefundedAmount = payment.getRefundedAmount().add(amount);
        if (newRefundedAmount.compareTo(payment.getAmount()) > 0) {
            throw new BusinessRuleException("Refund amount exceeds the remaining refundable balance");
        }
        payment.setRefundedAmount(newRefundedAmount);
        payment.setStatus(newRefundedAmount.compareTo(payment.getAmount()) == 0
                ? PaymentStatus.REFUNDED
                : PaymentStatus.PARTIALLY_REFUNDED);
        paymentRepository.save(payment);
    }
}
