package com.dmg.hkecom.order;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.order.dto.OrderResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderServiceImpl(orderRepository);
    }

    private CreateOrderCommand command() {
        AllocationCommand allocation = new AllocationCommand(10L, 2);
        CreateOrderItemCommand item = new CreateOrderItemCommand(100L, "Widget", "SKU-1", 2,
                new BigDecimal("25.00"), BigDecimal.ZERO, null, new BigDecimal("9.00"),
                new BigDecimal("59.00"), List.of(allocation));
        return new CreateOrderCommand(1L, "key-1", "123 Main St", List.of(item),
                new BigDecimal("50.00"), BigDecimal.ZERO, BigDecimal.ZERO, null,
                new BigDecimal("9.00"), new BigDecimal("59.00"));
    }

    @Test
    void createOrderBuildsOrderWithItemsAndAllocations() {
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
    }

    @Test
    void createOrderTranslatesDuplicateIdempotencyKeyIntoConflict() {
        when(orderRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> orderService.createOrder(command()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void attachPaymentSetsPaymentIdAndReturnsUpdatedResponse() {
        Order order = Order.builder().id(1L).customerId(1L).status(OrderStatus.PLACED)
                .idempotencyKey("key-1").shippingAddress("Addr").subtotal(BigDecimal.TEN)
                .totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO).totalTax(BigDecimal.ZERO)
                .grandTotal(BigDecimal.TEN).build();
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
        Order order = Order.builder().id(1L).customerId(1L).status(OrderStatus.PLACED)
                .idempotencyKey("key-1").shippingAddress("Addr").subtotal(BigDecimal.TEN)
                .totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO).totalTax(BigDecimal.ZERO)
                .grandTotal(BigDecimal.TEN).build();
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
}
