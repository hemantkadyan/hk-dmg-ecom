package com.dmg.hkecom.checkout;

import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.fulfillment.FulfillmentService;
import com.dmg.hkecom.inventory.InventoryAdjustmentLine;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.WarehouseAllocationLine;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.payment.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
class OrderCancellationServiceImpl implements OrderCancellationService {

    private final OrderService orderService;
    private final InventoryService inventoryService;
    private final FulfillmentService fulfillmentService;
    private final PaymentService paymentService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public OrderResponse cancel(Long orderId, String actorEmail) {
        OrderResponse cancelled = orderService.transition(orderId, OrderStatus.CANCELLED, actorEmail);

        Set<Long> warehouseIds = orderService.getWarehouseIdsForOrder(orderId);
        Set<Long> alreadyShippedWarehouseIds = fulfillmentService.cancelAssignmentsForOrder(orderId);

        List<InventoryAdjustmentLine> releaseLines = new ArrayList<>();
        for (Long warehouseId : warehouseIds) {
            if (alreadyShippedWarehouseIds.contains(warehouseId)) {
                continue;
            }
            for (WarehouseAllocationLine line : orderService.getWarehouseAllocations(orderId, warehouseId)) {
                releaseLines.add(new InventoryAdjustmentLine(line.productId(), warehouseId, line.quantity()));
            }
        }
        if (!releaseLines.isEmpty()) {
            inventoryService.release(releaseLines);
        }

        if (cancelled.paymentId() != null) {
            paymentService.refund(cancelled.paymentId(), cancelled.grandTotal());
            eventPublisher.publishEvent(new RefundProcessedEvent(cancelled.paymentId(), orderId,
                    cancelled.customerId(), cancelled.grandTotal(), actorEmail));
        }

        return cancelled;
    }
}
