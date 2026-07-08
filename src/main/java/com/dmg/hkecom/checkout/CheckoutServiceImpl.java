package com.dmg.hkecom.checkout;

import com.dmg.hkecom.cart.CartService;
import com.dmg.hkecom.cart.dto.CartItemResponse;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.checkout.dto.CheckoutRequest;
import com.dmg.hkecom.common.event.OrderPlacedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.inventory.ReservationAllocation;
import com.dmg.hkecom.inventory.ReservationRequestLine;
import com.dmg.hkecom.order.AllocationCommand;
import com.dmg.hkecom.order.CreateOrderCommand;
import com.dmg.hkecom.order.CreateOrderItemCommand;
import com.dmg.hkecom.order.OrderService;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.payment.PaymentResult;
import com.dmg.hkecom.payment.PaymentService;
import com.dmg.hkecom.pricing.CouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class CheckoutServiceImpl implements CheckoutService {

    private final CartService cartService;
    private final InventoryService inventoryService;
    private final PaymentService paymentService;
    private final OrderService orderService;
    private final CouponService couponService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public OrderResponse checkout(Long customerId, String customerEmail, CheckoutRequest request, String idempotencyKey) {
        Optional<OrderResponse> existing = orderService.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        CartResponse cart = cartService.view(customerId, request.couponCode());
        if (cart.items().isEmpty()) {
            throw new BusinessRuleException("Cannot checkout an empty cart");
        }

        List<ReservationRequestLine> reservationLines = cart.items().stream()
                .map(item -> new ReservationRequestLine(item.productId(), item.quantity()))
                .toList();
        List<ReservationAllocation> allocations = inventoryService.reserve(reservationLines);
        Map<Long, List<ReservationAllocation>> allocationsByProduct = allocations.stream()
                .collect(Collectors.groupingBy(ReservationAllocation::productId));

        List<CreateOrderItemCommand> itemCommands = cart.items().stream()
                .map(item -> toItemCommand(item, allocationsByProduct))
                .toList();

        CreateOrderCommand orderCommand = new CreateOrderCommand(customerId, customerEmail, idempotencyKey, request.shippingAddress(),
                itemCommands, cart.subtotal(), cart.totalDiscount(), cart.couponDiscount(), cart.appliedCouponCode(),
                cart.totalTax(), cart.grandTotal());
        OrderResponse order = orderService.createOrder(orderCommand);

        PaymentResult paymentResult = paymentService.capture(order.id(), cart.grandTotal(), request.cardNumber());
        if (!paymentResult.approved()) {
            throw new BusinessRuleException("Payment was declined");
        }
        order = orderService.attachPayment(order.id(), paymentResult.paymentId());

        if (request.couponCode() != null && !request.couponCode().isBlank()) {
            BigDecimal subtotalAfterAutoDiscount = cart.subtotal().subtract(cart.totalDiscount());
            couponService.redeem(request.couponCode(), customerId, subtotalAfterAutoDiscount);
        }

        cartService.clear(customerId);

        eventPublisher.publishEvent(new OrderPlacedEvent(order.id(), customerId, customerEmail, cart.grandTotal()));

        return order;
    }

    private CreateOrderItemCommand toItemCommand(CartItemResponse item, Map<Long, List<ReservationAllocation>> allocationsByProduct) {
        List<AllocationCommand> allocationCommands = allocationsByProduct.getOrDefault(item.productId(), List.of()).stream()
                .map(a -> new AllocationCommand(a.warehouseId(), a.quantity()))
                .toList();
        return new CreateOrderItemCommand(item.productId(), item.productName(), item.productSku(), item.quantity(),
                item.currentUnitPrice(), item.lineDiscount(), item.appliedDiscountName(), item.lineTax(),
                item.lineTotal(), allocationCommands);
    }
}
