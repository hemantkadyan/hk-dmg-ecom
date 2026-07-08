package com.dmg.hkecom.notification;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.order.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class NotificationEventListenerTest {

    @Mock
    private NotificationService notificationService;

    private NotificationEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new NotificationEventListener(notificationService);
    }

    @Test
    void onOrderPlacedCreatesNotificationForCustomer() {
        listener.onOrderPlaced(new OrderPlacedEvent(5L, 7L, "customer@example.com", new BigDecimal("100.00")));

        verify(notificationService).create(eq(7L), eq(NotificationType.ORDER_PLACED), contains("#5"));
    }

    @Test
    void onOrderStatusChangedCreatesNotificationForCustomer() {
        listener.onOrderStatusChanged(new OrderStatusChangedEvent(5L, 7L, OrderStatus.PLACED, OrderStatus.CONFIRMED, "staff@example.com"));

        verify(notificationService).create(eq(7L), eq(NotificationType.ORDER_STATUS_CHANGED), contains("CONFIRMED"));
    }

    @Test
    void onRefundProcessedCreatesNotificationForCustomer() {
        listener.onRefundProcessed(new RefundProcessedEvent(55L, 5L, 7L, new BigDecimal("50.00"), "admin@example.com"));

        verify(notificationService).create(eq(7L), eq(NotificationType.REFUND_PROCESSED), contains("50.00"));
    }
}
