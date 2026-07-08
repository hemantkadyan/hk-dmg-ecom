package com.dmg.hkecom.order;

import com.dmg.hkecom.user.User;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Backs the "admin, or the order's own customer" authorization rule used on order
 * detail/history endpoints, referenced from @PreAuthorize SpEL expressions.
 */
@Component("orderAccessGuard")
public class OrderAccessGuard {

    private final OrderRepository orderRepository;

    OrderAccessGuard(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public boolean isOwner(Authentication authentication, Long orderId) {
        if (!(authentication.getPrincipal() instanceof User user)) {
            return false;
        }
        return orderRepository.findById(orderId)
                .map(order -> order.getCustomerId().equals(user.getId()))
                .orElse(false);
    }
}
