package com.dmg.hkecom.order;

import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.order.dto.OrderStatusHistoryResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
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
class OrderServiceImplTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderServiceImpl(orderRepository, orderStatusHistoryRepository, eventPublisher);
    }

    private CreateOrderCommand command() {
        AllocationCommand allocation = new AllocationCommand(10L, 2);
        CreateOrderItemCommand item = new CreateOrderItemCommand(100L, "Widget", "SKU-1", 2,
                new BigDecimal("25.00"), BigDecimal.ZERO, null, new BigDecimal("9.00"),
                new BigDecimal("59.00"), List.of(allocation));
        return new CreateOrderCommand(1L, "customer@example.com", "key-1", "123 Main St", List.of(item),
                new BigDecimal("50.00"), BigDecimal.ZERO, BigDecimal.ZERO, null,
                new BigDecimal("9.00"), new BigDecimal("59.00"));
    }

    private Order order(Long id, OrderStatus status) {
        return Order.builder().id(id).customerId(1L).status(status)
                .idempotencyKey("key-1").shippingAddress("Addr").subtotal(BigDecimal.TEN)
                .totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO).totalTax(BigDecimal.ZERO)
                .grandTotal(BigDecimal.TEN).build();
    }

    @Test
    void createOrderBuildsOrderWithItemsAndAllocationsAndInitialHistory() {
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.createOrder(command());

        assertThat(response.customerId()).isEqualTo(1L);
        assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(response.idempotencyKey()).isEqualTo("key-1");
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).productId()).isEqualTo(100L);
        assertThat(response.grandTotal()).isEqualByComparingTo("59.00");

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        assertThat(captor.getValue().getItems()).hasSize(1);
        assertThat(captor.getValue().getItems().get(0).getAllocations()).hasSize(1);
        assertThat(captor.getValue().getItems().get(0).getAllocations().get(0).getWarehouseId()).isEqualTo(10L);

        ArgumentCaptor<OrderStatusHistory> historyCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(historyCaptor.capture());
        assertThat(historyCaptor.getValue().getPreviousStatus()).isNull();
        assertThat(historyCaptor.getValue().getNewStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(historyCaptor.getValue().getActorEmail()).isEqualTo("customer@example.com");
    }

    @Test
    void createOrderTranslatesDuplicateIdempotencyKeyIntoConflict() {
        when(orderRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> orderService.createOrder(command()))
                .isInstanceOf(ConflictException.class);

        verify(orderStatusHistoryRepository, never()).save(any());
    }

    @Test
    void attachPaymentSetsPaymentIdAndReturnsUpdatedResponse() {
        Order order = order(1L, OrderStatus.PLACED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.attachPayment(1L, 55L);

        assertThat(response.paymentId()).isEqualTo(55L);
    }

    @Test
    void attachPaymentRejectsUnknownOrder() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.attachPayment(99L, 1L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void findByIdempotencyKeyReturnsMappedResponseWhenFound() {
        Order order = order(1L, OrderStatus.PLACED);
        when(orderRepository.findByIdempotencyKeyWithItems("key-1")).thenReturn(Optional.of(order));

        Optional<OrderResponse> response = orderService.findByIdempotencyKey("key-1");

        assertThat(response).isPresent();
        assertThat(response.get().idempotencyKey()).isEqualTo("key-1");
    }

    @Test
    void findByIdempotencyKeyReturnsEmptyWhenNotFound() {
        when(orderRepository.findByIdempotencyKeyWithItems("missing")).thenReturn(Optional.empty());

        assertThat(orderService.findByIdempotencyKey("missing")).isEmpty();
    }

    @Test
    void transitionAppliesLegalTransitionAndRecordsHistory() {
        Order order = order(1L, OrderStatus.PLACED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.transition(1L, OrderStatus.CONFIRMED, "staff@example.com");

        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
        ArgumentCaptor<OrderStatusHistory> captor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(captor.capture());
        assertThat(captor.getValue().getPreviousStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(captor.getValue().getNewStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(captor.getValue().getActorEmail()).isEqualTo("staff@example.com");

        ArgumentCaptor<OrderStatusChangedEvent> eventCaptor = ArgumentCaptor.forClass(OrderStatusChangedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().orderId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().customerId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().previousStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(eventCaptor.getValue().newStatus()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void transitionRejectsIllegalTransition() {
        Order order = order(1L, OrderStatus.PLACED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.transition(1L, OrderStatus.PACKED, "staff@example.com"))
                .isInstanceOf(BusinessRuleException.class);

        verify(orderRepository, never()).save(any());
        verify(orderStatusHistoryRepository, never()).save(any());
    }

    @Test
    void transitionRejectsUnknownOrder() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.transition(99L, OrderStatus.CONFIRMED, "staff@example.com"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void transitionRejectsFromTerminalState() {
        Order order = order(1L, OrderStatus.CANCELLED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.transition(1L, OrderStatus.CONFIRMED, "staff@example.com"))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void getReturnsOrderResponse() {
        Order order = order(1L, OrderStatus.PLACED);
        when(orderRepository.findById(1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.get(1L);

        assertThat(response.id()).isEqualTo(1L);
    }

    @Test
    void getThrowsNotFoundForUnknownOrder() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listForCustomerMapsPageOfEntitiesToResponses() {
        Order order = order(1L, OrderStatus.PLACED);
        Pageable pageable = PageRequest.of(0, 10);
        Page<Order> page = new PageImpl<>(List.of(order), pageable, 1);
        when(orderRepository.findByCustomerId(1L, OrderStatus.PLACED, pageable)).thenReturn(page);

        Page<OrderResponse> result = orderService.listForCustomer(1L, OrderStatus.PLACED, pageable);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void listAllMapsPageOfEntitiesToResponses() {
        Order order = order(1L, OrderStatus.PLACED);
        Pageable pageable = PageRequest.of(0, 10);
        Page<Order> page = new PageImpl<>(List.of(order), pageable, 1);
        when(orderRepository.findAllByOptionalStatus(null, pageable)).thenReturn(page);

        Page<OrderResponse> result = orderService.listAll(null, pageable);

        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void historyReturnsMappedEntriesForKnownOrder() {
        when(orderRepository.existsById(1L)).thenReturn(true);
        OrderStatusHistory entry = OrderStatusHistory.builder().id(1L).orderId(1L)
                .previousStatus(null).newStatus(OrderStatus.PLACED).actorEmail("customer@example.com").build();
        when(orderStatusHistoryRepository.findByOrderIdOrderByTransitionedAtDesc(1L)).thenReturn(List.of(entry));

        List<OrderStatusHistoryResponse> history = orderService.history(1L);

        assertThat(history).hasSize(1);
        assertThat(history.get(0).newStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void historyRejectsUnknownOrder() {
        when(orderRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> orderService.history(99L))
                .isInstanceOf(NotFoundException.class);
    }

    private Order orderWithAllocations() {
        Order order = order(1L, OrderStatus.PLACED);
        OrderItem itemA = OrderItem.builder().order(order).productId(100L).productName("Widget").productSku("SKU-A")
                .quantity(5).unitPrice(BigDecimal.TEN).lineDiscount(BigDecimal.ZERO).lineTax(BigDecimal.ZERO)
                .lineTotal(BigDecimal.TEN).build();
        itemA.getAllocations().add(OrderItemAllocation.builder().orderItem(itemA).warehouseId(10L).quantity(2).build());
        itemA.getAllocations().add(OrderItemAllocation.builder().orderItem(itemA).warehouseId(20L).quantity(3).build());
        OrderItem itemB = OrderItem.builder().order(order).productId(200L).productName("Gadget").productSku("SKU-B")
                .quantity(5).unitPrice(BigDecimal.TEN).lineDiscount(BigDecimal.ZERO).lineTax(BigDecimal.ZERO)
                .lineTotal(BigDecimal.TEN).build();
        itemB.getAllocations().add(OrderItemAllocation.builder().orderItem(itemB).warehouseId(10L).quantity(5).build());
        order.getItems().add(itemA);
        order.getItems().add(itemB);
        return order;
    }

    @Test
    void getWarehouseIdsForOrderReturnsDistinctWarehouseIdsAcrossAllItems() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(orderWithAllocations()));

        Set<Long> warehouseIds = orderService.getWarehouseIdsForOrder(1L);

        assertThat(warehouseIds).containsExactlyInAnyOrder(10L, 20L);
    }

    @Test
    void getWarehouseIdsForOrderRejectsUnknownOrder() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getWarehouseIdsForOrder(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getWarehouseAllocationsReturnsOnlyLinesForRequestedWarehouse() {
        when(orderRepository.findById(1L)).thenReturn(Optional.of(orderWithAllocations()));

        List<WarehouseAllocationLine> lines = orderService.getWarehouseAllocations(1L, 10L);

        assertThat(lines).containsExactlyInAnyOrder(
                new WarehouseAllocationLine(100L, 2),
                new WarehouseAllocationLine(200L, 5));
    }

    @Test
    void getWarehouseAllocationsRejectsUnknownOrder() {
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getWarehouseAllocations(99L, 10L))
                .isInstanceOf(NotFoundException.class);
    }
}
