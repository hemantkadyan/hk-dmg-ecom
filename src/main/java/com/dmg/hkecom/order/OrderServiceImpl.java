package com.dmg.hkecom.order;

import com.dmg.hkecom.common.event.OrderStatusChangedEvent;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.order.dto.OrderItemResponse;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.order.dto.OrderStatusHistoryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final ApplicationEventPublisher eventPublisher;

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
        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(order.getId())
                .previousStatus(null)
                .newStatus(OrderStatus.PLACED)
                .actorEmail(command.customerEmail())
                .build());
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

    @Override
    @Transactional
    public OrderResponse transition(Long orderId, OrderStatus newStatus, String actorEmail) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> NotFoundException.of("Order", orderId));
        OrderStatus previousStatus = order.getStatus();
        if (!previousStatus.canTransitionTo(newStatus)) {
            throw new BusinessRuleException("Cannot transition order from %s to %s".formatted(previousStatus, newStatus));
        }
        order.setStatus(newStatus);
        orderRepository.save(order);
        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .orderId(orderId)
                .previousStatus(previousStatus)
                .newStatus(newStatus)
                .actorEmail(actorEmail)
                .build());
        eventPublisher.publishEvent(new OrderStatusChangedEvent(orderId, order.getCustomerId(), previousStatus, newStatus, actorEmail));
        return toResponse(order);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponse get(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> NotFoundException.of("Order", orderId));
        return toResponse(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> listForCustomer(Long customerId, OrderStatus statusFilter, Pageable pageable) {
        return orderRepository.findByCustomerId(customerId, statusFilter, pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderResponse> listAll(OrderStatus statusFilter, Pageable pageable) {
        return orderRepository.findAllByOptionalStatus(statusFilter, pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderStatusHistoryResponse> history(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw NotFoundException.of("Order", orderId);
        }
        return orderStatusHistoryRepository.findByOrderIdOrderByTransitionedAtDesc(orderId).stream()
                .map(h -> new OrderStatusHistoryResponse(h.getId(), h.getPreviousStatus(), h.getNewStatus(),
                        h.getActorEmail(), h.getTransitionedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> getWarehouseIdsForOrder(Long orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> NotFoundException.of("Order", orderId));
        return order.getItems().stream()
                .flatMap(item -> item.getAllocations().stream())
                .map(OrderItemAllocation::getWarehouseId)
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional(readOnly = true)
    public List<WarehouseAllocationLine> getWarehouseAllocations(Long orderId, Long warehouseId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> NotFoundException.of("Order", orderId));
        List<WarehouseAllocationLine> lines = new ArrayList<>();
        for (OrderItem item : order.getItems()) {
            for (OrderItemAllocation allocation : item.getAllocations()) {
                if (allocation.getWarehouseId().equals(warehouseId)) {
                    lines.add(new WarehouseAllocationLine(item.getProductId(), allocation.getQuantity()));
                }
            }
        }
        return lines;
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
