package com.dmg.hkecom.audit;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.common.event.StockAdjustedEvent;
import com.dmg.hkecom.order.OrderStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class AuditEventListenerTest {

    @Mock
    private AuditService auditService;

    private AuditEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new AuditEventListener(auditService, new ObjectMapper());
    }

    @Test
    void onOrderPlacedRecordsAuditEntry() throws Exception {
        listener.onOrderPlaced(new OrderPlacedEvent(5L, 7L, "customer@example.com", new BigDecimal("100.00")));

        verify(auditService).record(eq("customer@example.com"), eq("ORDER_PLACED"), eq("Order"), eq(5L), contains("100.00"));
    }

    @Test
    void onOrderStatusChangedRecordsAuditEntry() throws Exception {
        listener.onOrderStatusChanged(new OrderStatusChangedEvent(5L, 7L, OrderStatus.PLACED, OrderStatus.CONFIRMED, "staff@example.com"));

        verify(auditService).record(eq("staff@example.com"), eq("ORDER_STATUS_CHANGED"), eq("Order"), eq(5L), contains("CONFIRMED"));
    }

    @Test
    void onRefundProcessedRecordsAuditEntry() throws Exception {
        listener.onRefundProcessed(new RefundProcessedEvent(55L, 5L, 7L, new BigDecimal("50.00"), "admin@example.com"));

        verify(auditService).record(eq("admin@example.com"), eq("REFUND_PROCESSED"), eq("Payment"), eq(55L), contains("50.00"));
    }

    @Test
    void onStockAdjustedRecordsAuditEntry() throws Exception {
        listener.onStockAdjusted(new StockAdjustedEvent(20L, 100L, 10L, 5, "Restock", "admin@example.com"));

        verify(auditService).record(eq("admin@example.com"), eq("STOCK_ADJUSTED"), eq("InventoryItem"), eq(20L), contains("Restock"));
    }
}
