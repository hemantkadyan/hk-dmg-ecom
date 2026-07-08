package com.dmg.hkecom.order;

import com.dmg.hkecom.checkout.OrderCancellationService;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.order.dto.OrderStatusHistoryResponse;
import com.dmg.hkecom.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final OrderCancellationService orderCancellationService;

    @GetMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public Page<OrderResponse> listMine(@AuthenticationPrincipal User user,
                                         @RequestParam(required = false) OrderStatus status,
                                         Pageable pageable) {
        return orderService.listForCustomer(user.getId(), status, pageable);
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<OrderResponse> listAll(@RequestParam(required = false) OrderStatus status, Pageable pageable) {
        return orderService.listAll(status, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or @orderAccessGuard.isOwner(authentication, #id)")
    public OrderResponse get(@PathVariable Long id) {
        return orderService.get(id);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasRole('ADMIN') or @orderAccessGuard.isOwner(authentication, #id)")
    public List<OrderStatusHistoryResponse> history(@PathVariable Long id) {
        return orderService.history(id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('ADMIN') or @orderAccessGuard.isOwner(authentication, #id)")
    public OrderResponse cancel(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return orderCancellationService.cancel(id, user.getEmail());
    }
}
