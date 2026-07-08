package com.dmg.hkecom.order;

import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.order.dto.OrderStatusHistoryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface OrderService {

    OrderResponse createOrder(CreateOrderCommand command);

    OrderResponse attachPayment(Long orderId, Long paymentId);

    Optional<OrderResponse> findByIdempotencyKey(String idempotencyKey);

    OrderResponse transition(Long orderId, OrderStatus newStatus, String actorEmail);

    OrderResponse get(Long orderId);

    Page<OrderResponse> listForCustomer(Long customerId, OrderStatus statusFilter, Pageable pageable);

    Page<OrderResponse> listAll(OrderStatus statusFilter, Pageable pageable);

    List<OrderStatusHistoryResponse> history(Long orderId);

    Set<Long> getWarehouseIdsForOrder(Long orderId);

    List<WarehouseAllocationLine> getWarehouseAllocations(Long orderId, Long warehouseId);
}
