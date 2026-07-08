package com.dmg.hkecom.notification;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.event.RefundProcessedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Turns domain events into in-app notification records, off the request thread and only
 * after the publishing transaction commits.
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) {
        notificationService.create(event.customerId(), NotificationType.ORDER_PLACED,
                "Your order #%d has been placed for ₹%s".formatted(event.orderId(), event.totalAmount()));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        notificationService.create(event.customerId(), NotificationType.ORDER_STATUS_CHANGED,
                "Your order #%d status changed to %s".formatted(event.orderId(), event.newStatus()));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundProcessed(RefundProcessedEvent event) {
        notificationService.create(event.customerId(), NotificationType.REFUND_PROCESSED,
                "A refund of ₹%s has been processed for order #%d".formatted(event.amount(), event.orderId()));
    }
}
