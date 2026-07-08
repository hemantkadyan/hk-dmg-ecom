package com.dmg.hkecom.checkout;

import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.fulfillment.FulfillmentService;
import com.dmg.hkecom.inventory.InventoryAdjustmentLine;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.WarehouseAllocationLine;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.payment.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderCancellationServiceImplTest {

    @Mock
    private OrderService orderService;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private FulfillmentService fulfillmentService;
    @Mock
    private PaymentService paymentService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private OrderCancellationServiceImpl cancellationService;

    @BeforeEach
    void setUp() {
        cancellationService = new OrderCancellationServiceImpl(orderService, inventoryService, fulfillmentService, paymentService, eventPublisher);
    }

    private OrderResponse response(Long paymentId, BigDecimal grandTotal) {
        return new OrderResponse(1L, 7L, OrderStatus.CANCELLED, "key-1", "123 Main St", List.of(),
                grandTotal, BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, grandTotal, paymentId, Instant.now());
    }

    @Test
    void cancelReleasesInventoryAndRefundsWhenPaymentCaptured() {
        when(orderService.transition(1L, OrderStatus.CANCELLED, "customer@example.com"))
                .thenReturn(response(55L, new BigDecimal("100.00")));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L));
        when(fulfillmentService.cancelAssignmentsForOrder(1L)).thenReturn(Set.of());
        when(orderService.getWarehouseAllocations(1L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(100L, 2)));

        OrderResponse result = cancellationService.cancel(1L, "customer@example.com");

        assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
        ArgumentCaptor<List<InventoryAdjustmentLine>> captor = ArgumentCaptor.forClass(List.class);
        verify(inventoryService).release(captor.capture());
        assertThat(captor.getValue()).containsExactly(new InventoryAdjustmentLine(100L, 10L, 2));
        verify(paymentService).refund(55L, new BigDecimal("100.00"));

        ArgumentCaptor<RefundProcessedEvent> eventCaptor = ArgumentCaptor.forClass(RefundProcessedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().paymentId()).isEqualTo(55L);
        assertThat(eventCaptor.getValue().orderId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().customerId()).isEqualTo(7L);
        assertThat(eventCaptor.getValue().amount()).isEqualByComparingTo("100.00");
    }

    @Test
    void cancelSkipsInventoryReleaseForWarehousesThatAlreadyShipped() {
        when(orderService.transition(1L, OrderStatus.CANCELLED, "customer@example.com"))
                .thenReturn(response(55L, new BigDecimal("100.00")));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L, 20L));
        when(fulfillmentService.cancelAssignmentsForOrder(1L)).thenReturn(Set.of(20L));
        when(orderService.getWarehouseAllocations(1L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(100L, 2)));

        cancellationService.cancel(1L, "customer@example.com");

        ArgumentCaptor<List<InventoryAdjustmentLine>> captor = ArgumentCaptor.forClass(List.class);
        verify(inventoryService).release(captor.capture());
        assertThat(captor.getValue()).containsExactly(new InventoryAdjustmentLine(100L, 10L, 2));
        verify(orderService, never()).getWarehouseAllocations(1L, 20L);
    }

    @Test
    void cancelSkipsRefundWhenNoPaymentWasAttached() {
        when(orderService.transition(1L, OrderStatus.CANCELLED, "customer@example.com"))
                .thenReturn(response(null, new BigDecimal("100.00")));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of());
        when(fulfillmentService.cancelAssignmentsForOrder(1L)).thenReturn(Set.of());

        cancellationService.cancel(1L, "customer@example.com");

        verify(paymentService, never()).refund(any(), any());
    }

    @Test
    void cancelSkipsInventoryReleaseEntirelyWhenNoWarehousesAllocated() {
        when(orderService.transition(1L, OrderStatus.CANCELLED, "customer@example.com"))
                .thenReturn(response(55L, new BigDecimal("100.00")));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of());
        when(fulfillmentService.cancelAssignmentsForOrder(1L)).thenReturn(Set.of());

        cancellationService.cancel(1L, "customer@example.com");

        verify(inventoryService, never()).release(any());
    }

    @Test
    void cancelPropagatesIllegalTransitionAndSkipsAllSideEffects() {
        when(orderService.transition(1L, OrderStatus.CANCELLED, "customer@example.com"))
                .thenThrow(new BusinessRuleException("Cannot transition order from PACKED to CANCELLED"));

        assertThatThrownBy(() -> cancellationService.cancel(1L, "customer@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(fulfillmentService, never()).cancelAssignmentsForOrder(any());
        verify(inventoryService, never()).release(any());
        verify(paymentService, never()).refund(any(), any());
    }
}
