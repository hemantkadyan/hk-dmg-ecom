package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.fulfillment.dto.FulfillmentAssignmentResponse;
import com.dmg.hkecom.inventory.InventoryAdjustmentLine;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.WarehouseAllocationLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FulfillmentServiceImplTest {

    @Mock
    private FulfillmentAssignmentRepository assignmentRepository;
    @Mock
    private ShipmentRepository shipmentRepository;
    @Mock
    private OrderService orderService;
    @Mock
    private InventoryService inventoryService;

    private FulfillmentServiceImpl fulfillmentService;

    @BeforeEach
    void setUp() {
        fulfillmentService = new FulfillmentServiceImpl(assignmentRepository, shipmentRepository, orderService, inventoryService);
    }

    private FulfillmentAssignment assignment(Long id, Long orderId, Long warehouseId, FulfillmentStatus status) {
        return FulfillmentAssignment.builder().id(id).orderId(orderId).warehouseId(warehouseId).status(status).build();
    }

    @Test
    void createAssignmentsForOrderCreatesOnePerWarehouseAndConfirmsOrder() {
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L, 20L));

        fulfillmentService.createAssignmentsForOrder(1L);

        ArgumentCaptor<FulfillmentAssignment> captor = ArgumentCaptor.forClass(FulfillmentAssignment.class);
        verify(assignmentRepository, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(FulfillmentAssignment::getWarehouseId).containsExactlyInAnyOrder(10L, 20L);
        assertThat(captor.getAllValues()).allMatch(a -> a.getOrderId().equals(1L) && a.getStatus() == FulfillmentStatus.PENDING);
        verify(orderService).transition(1L, OrderStatus.CONFIRMED, "SYSTEM");
    }

    @Test
    void createAssignmentsForOrderStillConfirmsOrderWhenNoWarehousesAllocated() {
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of());

        fulfillmentService.createAssignmentsForOrder(1L);

        verify(assignmentRepository, never()).save(any());
        verify(orderService).transition(1L, OrderStatus.CONFIRMED, "SYSTEM");
    }

    @Test
    void queueForWarehouseReturnsMappedAssignmentsExcludingDelivered() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findByWarehouseIdAndStatusNotOrderByCreatedAt(10L, FulfillmentStatus.DELIVERED))
                .thenReturn(List.of(assignment));

        List<FulfillmentAssignmentResponse> queue = fulfillmentService.queueForWarehouse(10L);

        assertThat(queue).hasSize(1);
        assertThat(queue.get(0).id()).isEqualTo(1L);
        assertThat(queue.get(0).status()).isEqualTo(FulfillmentStatus.PENDING);
    }

    @Test
    void packTransitionsAssignmentAndAdvancesOrderWhenAllSiblingsReachPacked() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));

        FulfillmentAssignmentResponse response = fulfillmentService.pack(10L, 1L, "staff@example.com");

        assertThat(response.status()).isEqualTo(FulfillmentStatus.PACKED);
        verify(assignmentRepository).save(assignment);
        verify(orderService).transition(100L, OrderStatus.PACKED, "staff@example.com");
    }

    @Test
    void packDoesNotAdvanceOrderWhenOtherWarehouseAssignmentStillPending() {
        FulfillmentAssignment target = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        FulfillmentAssignment sibling = assignment(2L, 100L, 20L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(target, sibling));

        FulfillmentAssignmentResponse response = fulfillmentService.pack(10L, 1L, "staff@example.com");

        assertThat(response.status()).isEqualTo(FulfillmentStatus.PACKED);
        verify(orderService, never()).transition(eq(100L), any(), any());
    }

    @Test
    void packRejectsIllegalTransition() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PACKED);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));

        assertThatThrownBy(() -> fulfillmentService.pack(10L, 1L, "staff@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(assignmentRepository, never()).save(any());
        verify(orderService, never()).transition(any(), any(), any());
    }

    @Test
    void packRejectsUnknownAssignment() {
        when(assignmentRepository.findOrderIdById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> fulfillmentService.pack(10L, 99L, "staff@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void packRejectsWarehouseMismatch() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));

        assertThatThrownBy(() -> fulfillmentService.pack(999L, 1L, "staff@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void shipDeductsInventoryCreatesShipmentAndAdvancesOrderWhenAllSiblingsReachShipped() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PACKED);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));
        when(orderService.getWarehouseAllocations(100L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(500L, 3)));

        FulfillmentAssignmentResponse response = fulfillmentService.ship(10L, 1L, "staff@example.com");

        assertThat(response.status()).isEqualTo(FulfillmentStatus.SHIPPED);
        ArgumentCaptor<List<InventoryAdjustmentLine>> lineCaptor = ArgumentCaptor.forClass(List.class);
        verify(inventoryService).deductOnShip(lineCaptor.capture());
        assertThat(lineCaptor.getValue()).containsExactly(new InventoryAdjustmentLine(500L, 10L, 3));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepository).save(shipmentCaptor.capture());
        assertThat(shipmentCaptor.getValue().getFulfillmentAssignmentId()).isEqualTo(1L);
        assertThat(shipmentCaptor.getValue().getTrackingNumber()).startsWith("TRK-");

        verify(orderService).transition(100L, OrderStatus.SHIPPED, "staff@example.com");
    }

    @Test
    void shipDoesNotAdvanceOrderWhenOtherWarehouseAssignmentNotYetShipped() {
        FulfillmentAssignment target = assignment(1L, 100L, 10L, FulfillmentStatus.PACKED);
        FulfillmentAssignment sibling = assignment(2L, 100L, 20L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(target, sibling));
        when(orderService.getWarehouseAllocations(100L, 10L)).thenReturn(List.of());

        fulfillmentService.ship(10L, 1L, "staff@example.com");

        verify(orderService, never()).transition(eq(100L), any(), any());
        verify(shipmentRepository).save(any());
    }

    @Test
    void shipRejectsIllegalTransitionFromPending() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));

        assertThatThrownBy(() -> fulfillmentService.ship(10L, 1L, "staff@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(inventoryService, never()).deductOnShip(any());
        verify(shipmentRepository, never()).save(any());
    }

    @Test
    void deliverAdvancesOrderWhenAllSiblingsDelivered() {
        FulfillmentAssignment assignment = assignment(1L, 100L, 10L, FulfillmentStatus.SHIPPED);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(assignment));

        FulfillmentAssignmentResponse response = fulfillmentService.deliver(10L, 1L, "staff@example.com");

        assertThat(response.status()).isEqualTo(FulfillmentStatus.DELIVERED);
        verify(orderService).transition(100L, OrderStatus.DELIVERED, "staff@example.com");
    }

    @Test
    void deliverDoesNotAdvanceOrderWhenSiblingAssignmentWasCancelled() {
        FulfillmentAssignment target = assignment(1L, 100L, 10L, FulfillmentStatus.SHIPPED);
        FulfillmentAssignment cancelledSibling = assignment(2L, 100L, 20L, FulfillmentStatus.CANCELLED);
        when(assignmentRepository.findOrderIdById(1L)).thenReturn(Optional.of(100L));
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(target, cancelledSibling));

        FulfillmentAssignmentResponse response = fulfillmentService.deliver(10L, 1L, "staff@example.com");

        assertThat(response.status()).isEqualTo(FulfillmentStatus.DELIVERED);
        verify(orderService, never()).transition(eq(100L), any(), any());
    }

    @Test
    void cancelAssignmentsForOrderCancelsPendingAndPackedButLeavesShippedUntouched() {
        FulfillmentAssignment pending = assignment(1L, 100L, 10L, FulfillmentStatus.PENDING);
        FulfillmentAssignment packed = assignment(2L, 100L, 20L, FulfillmentStatus.PACKED);
        FulfillmentAssignment shipped = assignment(3L, 100L, 30L, FulfillmentStatus.SHIPPED);
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of(pending, packed, shipped));

        Set<Long> untouchedWarehouseIds = fulfillmentService.cancelAssignmentsForOrder(100L);

        assertThat(untouchedWarehouseIds).containsExactly(30L);
        assertThat(pending.getStatus()).isEqualTo(FulfillmentStatus.CANCELLED);
        assertThat(packed.getStatus()).isEqualTo(FulfillmentStatus.CANCELLED);
        assertThat(shipped.getStatus()).isEqualTo(FulfillmentStatus.SHIPPED);
        verify(assignmentRepository, times(2)).save(any());
    }

    @Test
    void cancelAssignmentsForOrderReturnsEmptySetWhenNoAssignmentsExist() {
        when(assignmentRepository.findByOrderIdForUpdate(100L)).thenReturn(List.of());

        Set<Long> untouchedWarehouseIds = fulfillmentService.cancelAssignmentsForOrder(100L);

        assertThat(untouchedWarehouseIds).isEmpty();
        verify(assignmentRepository, never()).save(any());
    }
}
