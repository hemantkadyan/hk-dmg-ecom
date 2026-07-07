package com.dmg.hkecom.cart;

import com.dmg.hkecom.cart.dto.AddCartItemRequest;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.cart.dto.UpdateCartItemRequest;
import com.dmg.hkecom.user.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CUSTOMER')")
public class CartController {

    private final CartService cartService;

    @GetMapping
    public CartResponse view(@AuthenticationPrincipal User user,
                              @RequestParam(required = false) String couponCode) {
        return cartService.view(user.getId(), couponCode);
    }

    @PostMapping("/items")
    public CartResponse addItem(@AuthenticationPrincipal User user, @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(user.getId(), request);
    }

    @PutMapping("/items/{productId}")
    public CartResponse updateQuantity(@AuthenticationPrincipal User user, @PathVariable Long productId,
                                        @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateQuantity(user.getId(), productId, request);
    }

    @DeleteMapping("/items/{productId}")
    public CartResponse removeItem(@AuthenticationPrincipal User user, @PathVariable Long productId) {
        return cartService.removeItem(user.getId(), productId);
    }

    @DeleteMapping
    public ResponseEntity<Void> clear(@AuthenticationPrincipal User user) {
        cartService.clear(user.getId());
        return ResponseEntity.noContent().build();
    }
}
