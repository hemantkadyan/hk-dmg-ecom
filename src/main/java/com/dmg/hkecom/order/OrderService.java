package com.dmg.hkecom.order;

import com.dmg.hkecom.order.dto.OrderResponse;

import java.util.Optional;

public interface OrderService {

    OrderResponse createOrder(CreateOrderCommand command);

    OrderResponse attachPayment(Long orderId, Long paymentId);

    Optional<OrderResponse> findByIdempotencyKey(String idempotencyKey);
}
