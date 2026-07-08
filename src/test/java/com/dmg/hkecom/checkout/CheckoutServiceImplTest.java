package com.dmg.hkecom.checkout;

import com.dmg.hkecom.cart.CartService;
import com.dmg.hkecom.cart.dto.CartItemResponse;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.checkout.dto.CheckoutRequest;
import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.inventory.InsufficientStockException;
import com.dmg.hkecom.inventory.ReservationAllocation;
import com.dmg.hkecom.inventory.ShortfallDetail;
import com.dmg.hkecom.order.CreateOrderCommand;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.dto.OrderItemResponse;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.payment.PaymentResult;
import com.dmg.hkecom.payment.PaymentService;
import com.dmg.hkecom.pricing.CouponService;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceImplTest {

    @Mock
    private CartService cartService;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private PaymentService paymentService;
    @Mock
    private OrderService orderService;
    @Mock
    private CouponService couponService;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private CheckoutServiceImpl checkoutService;

    @BeforeEach
    void setUp() {
        checkoutService = new CheckoutServiceImpl(cartService, inventoryService, paymentService, orderService, couponService, eventPublisher);
    }

    private CartItemResponse cartItem() {
        return new CartItemResponse(100L, 7L, "Widget", "SKU-1", 2, new BigDecimal("25.00"), new BigDecimal("25.00"),
                new BigDecimal("50.00"), BigDecimal.ZERO, null, new BigDecimal("9.00"), new BigDecimal("59.00"), List.of());
    }

    private CartResponse cartWithTotals(BigDecimal subtotal, BigDecimal totalDiscount, BigDecimal totalTax, BigDecimal grandTotal, String coupon) {
        return new CartResponse(1L, List.of(cartItem()), subtotal, totalDiscount, totalTax, coupon, BigDecimal.ZERO, grandTotal);
    }

    private OrderResponse orderResponse(Long id, Long paymentId) {
        OrderItemResponse item = new OrderItemResponse(100L, "Widget", "SKU-1", 2, new BigDecimal("25.00"),
                BigDecimal.ZERO, null, new BigDecimal("9.00"), new BigDecimal("59.00"));
        return new OrderResponse(id, 1L, com.dmg.hkecom.order.OrderStatus.PLACED, "key-1", "Addr",
                List.of(item), new BigDecimal("50.00"), BigDecimal.ZERO, BigDecimal.ZERO, null,
                new BigDecimal("9.00"), new BigDecimal("59.00"), paymentId, Instant.now());
    }

    @Test
    void checkoutReplaysExistingOrderWithoutReprocessing() {
        OrderResponse existing = orderResponse(1L, 5L);
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.of(existing));

        OrderResponse result = checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", null, "4111111111111111"), "key-1");

        assertThat(result).isEqualTo(existing);
        verify(cartService, never()).view(any(), any());
        verify(inventoryService, never()).reserve(anyList());
        verify(paymentService, never()).capture(any(), any(), any());
    }

    @Test
    void checkoutRejectsEmptyCart() {
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, null)).thenReturn(new CartResponse(null, List.of(), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.ZERO));

        assertThatThrownBy(() -> checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", null, "4111111111111111"), "key-1"))
                .isInstanceOf(BusinessRuleException.class);

        verify(inventoryService, never()).reserve(anyList());
    }

    @Test
    void checkoutHappyPathReservesCapturesCreatesOrderClearsCartAndPublishesEvent() {
        CartResponse cart = cartWithTotals(new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("9.00"), new BigDecimal("59.00"), null);
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, null)).thenReturn(cart);
        ReservationAllocation allocation = new ReservationAllocation(1L, 100L, 10L, 2);
        when(inventoryService.reserve(anyList())).thenReturn(List.of(allocation));
        OrderResponse created = orderResponse(1L, null);
        when(orderService.createOrder(any())).thenReturn(created);
        when(paymentService.capture(1L, new BigDecimal("59.00"), "4111111111111111"))
                .thenReturn(new PaymentResult(5L, true, "TXN-1"));
        OrderResponse withPayment = orderResponse(1L, 5L);
        when(orderService.attachPayment(1L, 5L)).thenReturn(withPayment);

        OrderResponse result = checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", null, "4111111111111111"), "key-1");

        assertThat(result.paymentId()).isEqualTo(5L);
        verify(cartService).clear(1L);
        verify(couponService, never()).redeem(any(), any(), any());
        ArgumentCaptor<OrderPlacedEvent> eventCaptor = ArgumentCaptor.forClass(OrderPlacedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().orderId()).isEqualTo(1L);
    }

    @Test
    void checkoutTreatsBlankCouponCodeAsNoCoupon() {
        CartResponse cart = cartWithTotals(new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("9.00"), new BigDecimal("59.00"), "  ");
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, "  ")).thenReturn(cart);
        when(inventoryService.reserve(anyList())).thenReturn(List.of(new ReservationAllocation(1L, 100L, 10L, 2)));
        when(orderService.createOrder(any())).thenReturn(orderResponse(1L, null));
        when(paymentService.capture(eq(1L), any(), any())).thenReturn(new PaymentResult(5L, true, "TXN-1"));
        when(orderService.attachPayment(1L, 5L)).thenReturn(orderResponse(1L, 5L));

        checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", "  ", "4111111111111111"), "key-1");

        verify(couponService, never()).redeem(any(), any(), any());
    }

    @Test
    void checkoutRedeemsCouponWhenPresent() {
        CartResponse cart = cartWithTotals(new BigDecimal("50.00"), new BigDecimal("5.00"), new BigDecimal("8.10"), new BigDecimal("43.10"), "SAVE10");
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, "SAVE10")).thenReturn(cart);
        when(inventoryService.reserve(anyList())).thenReturn(List.of(new ReservationAllocation(1L, 100L, 10L, 2)));
        when(orderService.createOrder(any())).thenReturn(orderResponse(1L, null));
        when(paymentService.capture(eq(1L), any(), any())).thenReturn(new PaymentResult(5L, true, "TXN-1"));
        when(orderService.attachPayment(1L, 5L)).thenReturn(orderResponse(1L, 5L));

        checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", "SAVE10", "4111111111111111"), "key-1");

        verify(couponService).redeem("SAVE10", 1L, new BigDecimal("45.00"));
    }

    @Test
    void checkoutThrowsAndDoesNotClearCartWhenPaymentDeclined() {
        CartResponse cart = cartWithTotals(new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("9.00"), new BigDecimal("59.00"), null);
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, null)).thenReturn(cart);
        when(inventoryService.reserve(anyList())).thenReturn(List.of(new ReservationAllocation(1L, 100L, 10L, 2)));
        when(orderService.createOrder(any())).thenReturn(orderResponse(1L, null));
        when(paymentService.capture(1L, new BigDecimal("59.00"), "4000000000000002"))
                .thenReturn(new PaymentResult(5L, false, null));

        assertThatThrownBy(() -> checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", null, "4000000000000002"), "key-1"))
                .isInstanceOf(BusinessRuleException.class);

        verify(cartService, never()).clear(any());
        verify(eventPublisher, never()).publishEvent(any());
        verify(orderService, never()).attachPayment(any(), any());
    }

    @Test
    void checkoutPropagatesInsufficientStockBeforeCreatingOrder() {
        CartResponse cart = cartWithTotals(new BigDecimal("50.00"), BigDecimal.ZERO, new BigDecimal("9.00"), new BigDecimal("59.00"), null);
        when(orderService.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        when(cartService.view(1L, null)).thenReturn(cart);
        when(inventoryService.reserve(anyList()))
                .thenThrow(new InsufficientStockException(List.of(new ShortfallDetail(100L, 2, 0))));

        assertThatThrownBy(() -> checkoutService.checkout(1L, "customer@example.com", new CheckoutRequest("Addr", null, "4111111111111111"), "key-1"))
                .isInstanceOf(InsufficientStockException.class);

        verify(orderService, never()).createOrder(any());
        verify(paymentService, never()).capture(any(), any(), any());
    }
}
