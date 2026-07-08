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
import com.dmg.hkecom.payment.PaymentService;
import com.dmg.hkecom.returns.dto.CreateReturnRequest;
import com.dmg.hkecom.returns.dto.ReturnItemLine;
import com.dmg.hkecom.returns.dto.ReturnItemResponse;
import com.dmg.hkecom.returns.dto.ReturnRequestResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
class ReturnServiceImpl implements ReturnService {

    private static final int RETURN_WINDOW_DAYS = 30;

    private final ReturnRequestRepository returnRequestRepository;
    private final OrderService orderService;
    private final InventoryService inventoryService;
    private final PaymentService paymentService;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public ReturnRequestResponse request(Long orderId, CreateReturnRequest request) {
        OrderResponse order = orderService.get(orderId);
        if (order.status() != OrderStatus.DELIVERED) {
            throw new BusinessRuleException("Returns can only be requested for delivered orders");
        }

        Instant deliveredAt = orderService.history(orderId).stream()
                .filter(h -> h.newStatus() == OrderStatus.DELIVERED)
                .findFirst()
                .map(h -> h.transitionedAt())
                .orElseThrow(() -> new IllegalStateException("Delivered order missing a DELIVERED history entry"));
        if (Instant.now().isAfter(deliveredAt.plus(RETURN_WINDOW_DAYS, ChronoUnit.DAYS))) {
            throw new BusinessRuleException("Return window has expired (%d days from delivery)".formatted(RETURN_WINDOW_DAYS));
        }

        for (ReturnItemLine line : request.items()) {
            OrderItemResponse orderItem = order.items().stream()
                    .filter(i -> i.productId().equals(line.productId()))
                    .findFirst()
                    .orElseThrow(() -> new BusinessRuleException("Product %d is not part of this order".formatted(line.productId())));
            int alreadyClaimed = claimedQuantityExcludingRejected(orderId, line.productId());
            if (line.quantity() > orderItem.quantity() - alreadyClaimed) {
                throw new BusinessRuleException("Return quantity for product %d exceeds remaining returnable quantity".formatted(line.productId()));
            }
        }

        ReturnRequest returnRequest = ReturnRequest.builder()
                .orderId(orderId)
                .customerId(order.customerId())
                .status(ReturnStatus.REQUESTED)
                .reason(request.reason())
                .build();
        for (ReturnItemLine line : request.items()) {
            returnRequest.getItems().add(ReturnItem.builder()
                    .returnRequest(returnRequest)
                    .productId(line.productId())
                    .quantity(line.quantity())
                    .build());
        }
        returnRequestRepository.save(returnRequest);
        return toResponse(returnRequest);
    }

    @Override
    @Transactional
    public ReturnRequestResponse approve(Long returnId, String actorEmail) {
        ReturnRequest returnRequest = decide(returnId, ReturnStatus.APPROVED, actorEmail);
        return toResponse(returnRequest);
    }

    @Override
    @Transactional
    public ReturnRequestResponse reject(Long returnId, String actorEmail) {
        ReturnRequest returnRequest = decide(returnId, ReturnStatus.REJECTED, actorEmail);
        return toResponse(returnRequest);
    }

    @Override
    @Transactional
    public ReturnRequestResponse receive(Long returnId, String actorEmail) {
        ReturnRequest returnRequest = returnRequestRepository.findById(returnId)
                .orElseThrow(() -> NotFoundException.of("ReturnRequest", returnId));
        if (!returnRequest.getStatus().canTransitionTo(ReturnStatus.RECEIVED)) {
            throw new BusinessRuleException("Cannot transition return from %s to RECEIVED".formatted(returnRequest.getStatus()));
        }

        for (ReturnItem item : returnRequest.getItems()) {
            Long warehouseId = primaryWarehouseIdForProduct(returnRequest.getOrderId(), item.getProductId());
            inventoryService.adjustStock(warehouseId, item.getProductId(),
                    new StockAdjustmentRequest(item.getQuantity(), "Return #%d received".formatted(returnId)), actorEmail);
        }

        returnRequest.setStatus(ReturnStatus.RECEIVED);
        returnRequest.setReceivedAt(Instant.now());
        returnRequestRepository.save(returnRequest);
        return toResponse(returnRequest);
    }

    @Override
    @Transactional
    public ReturnRequestResponse refund(Long returnId, String actorEmail) {
        ReturnRequest returnRequest = returnRequestRepository.findById(returnId)
                .orElseThrow(() -> NotFoundException.of("ReturnRequest", returnId));
        if (!returnRequest.getStatus().canTransitionTo(ReturnStatus.REFUNDED)) {
            throw new BusinessRuleException("Cannot transition return from %s to REFUNDED".formatted(returnRequest.getStatus()));
        }

        OrderResponse order = orderService.get(returnRequest.getOrderId());
        BigDecimal totalRefund = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (ReturnItem item : returnRequest.getItems()) {
            OrderItemResponse orderItem = order.items().stream()
                    .filter(i -> i.productId().equals(item.getProductId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Order item missing for previously-validated return line"));
            BigDecimal perUnit = orderItem.lineTotal().divide(BigDecimal.valueOf(orderItem.quantity()), 2, RoundingMode.HALF_UP);
            totalRefund = totalRefund.add(perUnit.multiply(BigDecimal.valueOf(item.getQuantity())));
        }
        paymentService.refund(order.paymentId(), totalRefund);
        eventPublisher.publishEvent(new RefundProcessedEvent(order.paymentId(), order.id(), order.customerId(), totalRefund, actorEmail));

        returnRequest.setStatus(ReturnStatus.REFUNDED);
        returnRequest.setRefundAmount(totalRefund);
        returnRequest.setRefundedAt(Instant.now());
        returnRequestRepository.save(returnRequest);

        if (isFullyReturned(order)) {
            orderService.transition(order.id(), OrderStatus.RETURNED, actorEmail);
        }
        return toResponse(returnRequest);
    }

    @Override
    @Transactional(readOnly = true)
    public ReturnRequestResponse get(Long returnId) {
        return returnRequestRepository.findById(returnId)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("ReturnRequest", returnId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReturnRequestResponse> listForOrder(Long orderId) {
        return returnRequestRepository.findByOrderId(orderId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReturnRequestResponse> listForCustomer(Long customerId, Pageable pageable) {
        return returnRequestRepository.findByCustomerId(customerId, pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReturnRequestResponse> listAll(Pageable pageable) {
        return returnRequestRepository.findAll(pageable).map(this::toResponse);
    }

    private ReturnRequest decide(Long returnId, ReturnStatus target, String actorEmail) {
        ReturnRequest returnRequest = returnRequestRepository.findById(returnId)
                .orElseThrow(() -> NotFoundException.of("ReturnRequest", returnId));
        if (!returnRequest.getStatus().canTransitionTo(target)) {
            throw new BusinessRuleException("Cannot transition return from %s to %s".formatted(returnRequest.getStatus(), target));
        }
        returnRequest.setStatus(target);
        returnRequest.setDecidedBy(actorEmail);
        returnRequest.setDecidedAt(Instant.now());
        returnRequestRepository.save(returnRequest);
        return returnRequest;
    }

    private int claimedQuantityExcludingRejected(Long orderId, Long productId) {
        return returnRequestRepository.findByOrderId(orderId).stream()
                .filter(r -> r.getStatus() != ReturnStatus.REJECTED)
                .flatMap(r -> r.getItems().stream())
                .filter(item -> item.getProductId().equals(productId))
                .mapToInt(ReturnItem::getQuantity)
                .sum();
    }

    private boolean isFullyReturned(OrderResponse order) {
        for (OrderItemResponse item : order.items()) {
            int refundedQuantity = returnRequestRepository.findByOrderId(order.id()).stream()
                    .filter(r -> r.getStatus() == ReturnStatus.REFUNDED)
                    .flatMap(r -> r.getItems().stream())
                    .filter(returnItem -> returnItem.getProductId().equals(item.productId()))
                    .mapToInt(ReturnItem::getQuantity)
                    .sum();
            if (refundedQuantity < item.quantity()) {
                return false;
            }
        }
        return true;
    }

    private Long primaryWarehouseIdForProduct(Long orderId, Long productId) {
        Set<Long> warehouseIds = orderService.getWarehouseIdsForOrder(orderId);
        Long bestWarehouseId = null;
        int bestQuantity = -1;
        for (Long warehouseId : warehouseIds) {
            for (WarehouseAllocationLine line : orderService.getWarehouseAllocations(orderId, warehouseId)) {
                if (line.productId().equals(productId) && line.quantity() > bestQuantity) {
                    bestQuantity = line.quantity();
                    bestWarehouseId = warehouseId;
                }
            }
        }
        if (bestWarehouseId == null) {
            throw new IllegalStateException("No warehouse allocation found for product %d on order %d".formatted(productId, orderId));
        }
        return bestWarehouseId;
    }

    private ReturnRequestResponse toResponse(ReturnRequest r) {
        return new ReturnRequestResponse(
                r.getId(),
                r.getOrderId(),
                r.getCustomerId(),
                r.getStatus(),
                r.getReason(),
                r.getItems().stream().map(i -> new ReturnItemResponse(i.getProductId(), i.getQuantity())).toList(),
                r.getDecidedBy(),
                r.getDecidedAt(),
                r.getReceivedAt(),
                r.getRefundAmount(),
                r.getRefundedAt(),
                r.getCreatedAt()
        );
    }
}
