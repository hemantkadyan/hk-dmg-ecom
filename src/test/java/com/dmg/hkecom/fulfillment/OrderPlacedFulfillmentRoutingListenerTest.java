package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.common.event.OrderPlacedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OrderPlacedFulfillmentRoutingListenerTest {

    @Mock
    private FulfillmentService fulfillmentService;

    @Test
    void onOrderPlacedDelegatesToFulfillmentServiceForThatOrder() {
        OrderPlacedFulfillmentRoutingListener listener = new OrderPlacedFulfillmentRoutingListener(fulfillmentService);

        listener.onOrderPlaced(new OrderPlacedEvent(42L, 7L, "customer@example.com", new BigDecimal("99.00")));

        verify(fulfillmentService).createAssignmentsForOrder(42L);
    }
}
