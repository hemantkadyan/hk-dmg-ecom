package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Routes a freshly placed order to per-warehouse fulfillment queues off the checkout
 * thread, running only after the placing transaction has committed.
 */
@Component
@RequiredArgsConstructor
public class OrderPlacedFulfillmentRoutingListener {

    private final FulfillmentService fulfillmentService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPlaced(OrderPlacedEvent event) {
        fulfillmentService.createAssignmentsForOrder(event.orderId());
    }
}
