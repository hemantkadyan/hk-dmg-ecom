package com.dmg.hkecom.returns;

import com.dmg.hkecom.common.event.RefundProcessedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.WarehouseAllocationLine;
import com.dmg.hkecom.order.dto.OrderItemResponse;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.order.dto.OrderStatusHistoryResponse;
import com.dmg.hkecom.payment.PaymentService;
import com.dmg.hkecom.returns.dto.CreateReturnRequest;
import com.dmg.hkecom.returns.dto.ReturnItemLine;
import com.dmg.hkecom.returns.dto.ReturnRequestResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReturnServiceImplTest {

    @Mock
    private ReturnRequestRepository returnRequestRepository;
    @Mock
    private OrderService orderService;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private PaymentService paymentService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private ReturnServiceImpl returnService;

    @BeforeEach
    void setUp() {
        returnService = new ReturnServiceImpl(returnRequestRepository, orderService, inventoryService, paymentService, eventPublisher);
    }

    private OrderItemResponse item(Long productId, int quantity, BigDecimal lineTotal) {
        return new OrderItemResponse(productId, "Widget", "SKU-" + productId, quantity, BigDecimal.TEN,
                BigDecimal.ZERO, null, BigDecimal.ZERO, lineTotal);
    }

    private OrderResponse order(Long id, OrderStatus status, Long paymentId, List<OrderItemResponse> items) {
        return new OrderResponse(id, 7L, status, "key-1", "123 Main St", items,
                BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.TEN, paymentId, Instant.now());
    }

    private void stubDeliveredHistory(Long orderId, Instant deliveredAt) {
        when(orderService.history(orderId)).thenReturn(List.of(
                new OrderStatusHistoryResponse(1L, OrderStatus.SHIPPED, OrderStatus.DELIVERED, "staff@example.com", deliveredAt)));
    }

    private ReturnRequest existingReturn(Long orderId, ReturnStatus status, Long productId, int quantity) {
        ReturnRequest r = ReturnRequest.builder().id(50L).orderId(orderId).customerId(7L).status(status).build();
        r.getItems().add(ReturnItem.builder().returnRequest(r).productId(productId).quantity(quantity).build());
        return r;
    }

    @Test
    void requestSucceedsAndPersistsItemsWhenWithinWindowAndQuantityValid() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(5, ChronoUnit.DAYS));
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of());
        when(returnRequestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReturnRequestResponse response = returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 2)), "damaged"));

        assertThat(response.status()).isEqualTo(ReturnStatus.REQUESTED);
        assertThat(response.customerId()).isEqualTo(7L);
        assertThat(response.reason()).isEqualTo("damaged");
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).quantity()).isEqualTo(2);
    }

    @Test
    void requestRejectsOrderNotDelivered() {
        OrderResponse order = order(1L, OrderStatus.SHIPPED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 1)), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void requestRejectsWhenReturnWindowExpired() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(31, ChronoUnit.DAYS));

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 1)), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void requestRejectsProductNotInOrder() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(5, ChronoUnit.DAYS));

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(999L, 1)), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void requestRejectsQuantityExceedingOrderedQuantity() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 2, new BigDecimal("20.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(5, ChronoUnit.DAYS));
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of());

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 3)), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void requestRejectsQuantityExceedingRemainingAfterPriorNonRejectedReturn() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(5, ChronoUnit.DAYS));
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of(existingReturn(1L, ReturnStatus.APPROVED, 100L, 3)));

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 3)), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void requestAllowsFullQuantityWhenPriorReturnWasRejected() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        stubDeliveredHistory(1L, Instant.now().minus(5, ChronoUnit.DAYS));
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of(existingReturn(1L, ReturnStatus.REJECTED, 100L, 3)));
        when(returnRequestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReturnRequestResponse response = returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 5)), null));

        assertThat(response.items().get(0).quantity()).isEqualTo(5);
    }

    @Test
    void approveTransitionsRequestedToApproved() {
        ReturnRequest r = ReturnRequest.builder().id(10L).orderId(1L).customerId(7L).status(ReturnStatus.REQUESTED).build();
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        ReturnRequestResponse response = returnService.approve(10L, "admin@example.com");

        assertThat(response.status()).isEqualTo(ReturnStatus.APPROVED);
        assertThat(response.decidedBy()).isEqualTo("admin@example.com");
    }

    @Test
    void approveRejectsIllegalTransition() {
        ReturnRequest r = ReturnRequest.builder().id(10L).orderId(1L).customerId(7L).status(ReturnStatus.REFUNDED).build();
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> returnService.approve(10L, "admin@example.com"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void approveRejectsUnknownReturn() {
        when(returnRequestRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> returnService.approve(99L, "admin@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void rejectTransitionsRequestedToRejected() {
        ReturnRequest r = ReturnRequest.builder().id(10L).orderId(1L).customerId(7L).status(ReturnStatus.REQUESTED).build();
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        ReturnRequestResponse response = returnService.reject(10L, "admin@example.com");

        assertThat(response.status()).isEqualTo(ReturnStatus.REJECTED);
    }

    @Test
    void requestThrowsIllegalStateWhenDeliveredOrderMissingDeliveredHistoryEntry() {
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 5, new BigDecimal("50.00"))));
        when(orderService.get(1L)).thenReturn(order);
        when(orderService.history(1L)).thenReturn(List.of(
                new OrderStatusHistoryResponse(1L, OrderStatus.PLACED, OrderStatus.CONFIRMED, "system", Instant.now())));

        assertThatThrownBy(() -> returnService.request(1L, new CreateReturnRequest(List.of(new ReturnItemLine(100L, 1)), null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void receiveRestocksEachItemAtItsPrimaryWarehouseAndTransitionsToReceived() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.APPROVED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L));
        when(orderService.getWarehouseAllocations(1L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(100L, 5)));

        ReturnRequestResponse response = returnService.receive(10L, "admin@example.com");

        assertThat(response.status()).isEqualTo(ReturnStatus.RECEIVED);
        verify(inventoryService).adjustStock(10L, 100L, new StockAdjustmentRequest(2, "Return #10 received"), "admin@example.com");
    }

    @Test
    void receivePicksWarehouseWithLargestAllocationWhenProductSplitAcrossWarehouses() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.APPROVED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L, 20L));
        when(orderService.getWarehouseAllocations(1L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(100L, 2)));
        when(orderService.getWarehouseAllocations(1L, 20L)).thenReturn(List.of(new WarehouseAllocationLine(100L, 5)));

        returnService.receive(10L, "admin@example.com");

        verify(inventoryService).adjustStock(20L, 100L, new StockAdjustmentRequest(2, "Return #10 received"), "admin@example.com");
    }

    @Test
    void receiveThrowsIllegalStateWhenNoWarehouseAllocationFoundForProduct() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.APPROVED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        when(orderService.getWarehouseIdsForOrder(1L)).thenReturn(Set.of(10L));
        when(orderService.getWarehouseAllocations(1L, 10L)).thenReturn(List.of(new WarehouseAllocationLine(999L, 5)));

        assertThatThrownBy(() -> returnService.receive(10L, "admin@example.com"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void receiveRejectsIllegalTransition() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> returnService.receive(10L, "admin@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(inventoryService, never()).adjustStock(any(), any(), any(), any());
    }

    @Test
    void receiveRejectsUnknownReturn() {
        when(returnRequestRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> returnService.receive(99L, "admin@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void refundComputesProportionalRefundAndTransitionsOrderToReturnedWhenFullyReturned() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.RECEIVED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(100L, 2, new BigDecimal("20.00"))));
        when(orderService.get(1L)).thenReturn(order);
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of(r));

        ReturnRequestResponse response = returnService.refund(10L, "admin@example.com");

        assertThat(response.status()).isEqualTo(ReturnStatus.REFUNDED);
        assertThat(response.refundAmount()).isEqualByComparingTo("20.00");
        verify(paymentService).refund(55L, new BigDecimal("20.00"));
        verify(orderService).transition(1L, OrderStatus.RETURNED, "admin@example.com");

        ArgumentCaptor<RefundProcessedEvent> eventCaptor = ArgumentCaptor.forClass(RefundProcessedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().paymentId()).isEqualTo(55L);
        assertThat(eventCaptor.getValue().orderId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().customerId()).isEqualTo(7L);
        assertThat(eventCaptor.getValue().amount()).isEqualByComparingTo("20.00");
    }

    @Test
    void refundLeavesOrderDeliveredWhenPartiallyReturned() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.RECEIVED, 100L, 3);
        ReturnRequest otherPendingReturn = existingReturn(1L, ReturnStatus.REQUESTED, 200L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(
                item(100L, 3, new BigDecimal("30.00")),
                item(200L, 2, new BigDecimal("20.00"))));
        when(orderService.get(1L)).thenReturn(order);
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of(r, otherPendingReturn));

        returnService.refund(10L, "admin@example.com");

        verify(orderService, never()).transition(any(), any(), any());
    }

    @Test
    void refundThrowsIllegalStateWhenOrderItemMissingForReturnLine() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.RECEIVED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));
        OrderResponse order = order(1L, OrderStatus.DELIVERED, 55L, List.of(item(999L, 2, new BigDecimal("20.00"))));
        when(orderService.get(1L)).thenReturn(order);

        assertThatThrownBy(() -> returnService.refund(10L, "admin@example.com"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refundRejectsIllegalTransition() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> returnService.refund(10L, "admin@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(paymentService, never()).refund(any(), any());
    }

    @Test
    void refundRejectsUnknownReturn() {
        when(returnRequestRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> returnService.refund(99L, "admin@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getReturnsMappedResponse() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        when(returnRequestRepository.findById(10L)).thenReturn(Optional.of(r));

        ReturnRequestResponse response = returnService.get(10L);

        assertThat(response.orderId()).isEqualTo(1L);
    }

    @Test
    void getThrowsNotFoundForUnknownReturn() {
        when(returnRequestRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> returnService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listForOrderMapsResults() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        when(returnRequestRepository.findByOrderId(1L)).thenReturn(List.of(r));

        List<ReturnRequestResponse> results = returnService.listForOrder(1L);

        assertThat(results).hasSize(1);
    }

    @Test
    void listForCustomerMapsPageOfResults() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        Pageable pageable = PageRequest.of(0, 10);
        Page<ReturnRequest> page = new PageImpl<>(List.of(r), pageable, 1);
        when(returnRequestRepository.findByCustomerId(7L, pageable)).thenReturn(page);

        Page<ReturnRequestResponse> results = returnService.listForCustomer(7L, pageable);

        assertThat(results.getContent()).hasSize(1);
    }

    @Test
    void listAllMapsPageOfResults() {
        ReturnRequest r = existingReturn(1L, ReturnStatus.REQUESTED, 100L, 2);
        Pageable pageable = PageRequest.of(0, 10);
        Page<ReturnRequest> page = new PageImpl<>(List.of(r), pageable, 1);
        when(returnRequestRepository.findAll(pageable)).thenReturn(page);

        Page<ReturnRequestResponse> results = returnService.listAll(pageable);

        assertThat(results.getContent()).hasSize(1);
    }
}
