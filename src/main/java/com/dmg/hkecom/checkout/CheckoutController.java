package com.dmg.hkecom.checkout;

import com.dmg.hkecom.checkout.dto.CheckoutRequest;
import com.dmg.hkecom.order.dto.OrderResponse;
import com.dmg.hkecom.user.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/checkout")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CUSTOMER')")
public class CheckoutController {

    private final CheckoutService checkoutService;

    @PostMapping
    public ResponseEntity<OrderResponse> checkout(@AuthenticationPrincipal User user,
                                                   @RequestHeader("Idempotency-Key") String idempotencyKey,
                                                   @Valid @RequestBody CheckoutRequest request) {
        OrderResponse order = checkoutService.checkout(user.getId(), user.getEmail(), request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }
}
