package com.dmg.hkecom.order;

import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.order.dto.OrderItemResponse;
import com.dmg.hkecom.order.dto.OrderResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;

    @Override
    @Transactional
    public OrderResponse createOrder(CreateOrderCommand command) {
        Order order = Order.builder()
                .customerId(command.customerId())
                .status(OrderStatus.PLACED)
                .idempotencyKey(command.idempotencyKey())
                .shippingAddress(command.shippingAddress())
                .subtotal(command.subtotal())
                .totalDiscount(command.totalDiscount())
                .couponDiscount(command.couponDiscount())
                .appliedCouponCode(command.appliedCouponCode())
                .totalTax(command.totalTax())
                .grandTotal(command.grandTotal())
                .build();

        for (CreateOrderItemCommand itemCommand : command.items()) {
            OrderItem item = OrderItem.builder()
                    .order(order)
                    .productId(itemCommand.productId())
                    .productName(itemCommand.productName())
                    .productSku(itemCommand.productSku())
                    .quantity(itemCommand.quantity())
                    .unitPrice(itemCommand.unitPrice())
                    .lineDiscount(itemCommand.lineDiscount())
                    .appliedDiscountName(itemCommand.appliedDiscountName())
                    .lineTax(itemCommand.lineTax())
                    .lineTotal(itemCommand.lineTotal())
                    .build();
            for (AllocationCommand allocationCommand : itemCommand.allocations()) {
                item.getAllocations().add(OrderItemAllocation.builder()
                        .orderItem(item)
                        .warehouseId(allocationCommand.warehouseId())
                        .quantity(allocationCommand.quantity())
                        .build());
            }
            order.getItems().add(item);
        }

        try {
            orderRepository.save(order);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A checkout is already in progress for this idempotency key");
        }
        return toResponse(order);
    }

    @Override
    @Transactional
    public OrderResponse attachPayment(Long orderId, Long paymentId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> NotFoundException.of("Order", orderId));
        order.setPaymentId(paymentId);
        orderRepository.save(order);
        return toResponse(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderResponse> findByIdempotencyKey(String idempotencyKey) {
        return orderRepository.findByIdempotencyKeyWithItems(idempotencyKey).map(this::toResponse);
    }

    private OrderResponse toResponse(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getStatus(),
                order.getIdempotencyKey(),
                order.getShippingAddress(),
                order.getItems().stream().map(this::toItemResponse).toList(),
                order.getSubtotal(),
                order.getTotalDiscount(),
                order.getCouponDiscount(),
                order.getAppliedCouponCode(),
                order.getTotalTax(),
                order.getGrandTotal(),
                order.getPaymentId(),
                order.getCreatedAt()
        );
    }

    private OrderItemResponse toItemResponse(OrderItem item) {
        return new OrderItemResponse(
                item.getProductId(),
                item.getProductName(),
                item.getProductSku(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getLineDiscount(),
                item.getAppliedDiscountName(),
                item.getLineTax(),
                item.getLineTotal()
        );
    }
}
