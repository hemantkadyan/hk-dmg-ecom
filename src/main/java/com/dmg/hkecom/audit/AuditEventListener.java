package com.dmg.hkecom.audit;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.common.event.StockAdjustedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Records an append-only audit trail entry for significant writes, off the request
 * thread and only after the publishing transaction commits.
 */
@Component
@RequiredArgsConstructor
class AuditEventListener {

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) throws JsonProcessingException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("customerId", event.customerId());
        payload.put("totalAmount", event.totalAmount());
        auditService.record(event.customerEmail(), "ORDER_PLACED", "Order", event.orderId(), objectMapper.writeValueAsString(payload));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) throws JsonProcessingException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("previousStatus", event.previousStatus());
        payload.put("newStatus", event.newStatus());
        auditService.record(event.actorEmail(), "ORDER_STATUS_CHANGED", "Order", event.orderId(), objectMapper.writeValueAsString(payload));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundProcessed(RefundProcessedEvent event) throws JsonProcessingException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", event.orderId());
        payload.put("amount", event.amount());
        auditService.record(event.actorEmail(), "REFUND_PROCESSED", "Payment", event.paymentId(), objectMapper.writeValueAsString(payload));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStockAdjusted(StockAdjustedEvent event) throws JsonProcessingException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", event.productId());
        payload.put("warehouseId", event.warehouseId());
        payload.put("quantityChange", event.quantityChange());
        payload.put("reason", event.reason());
        auditService.record(event.actorEmail(), "STOCK_ADJUSTED", "InventoryItem", event.inventoryItemId(), objectMapper.writeValueAsString(payload));
    }
}
