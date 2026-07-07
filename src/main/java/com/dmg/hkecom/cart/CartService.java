package com.dmg.hkecom.cart;

import com.dmg.hkecom.cart.dto.AddCartItemRequest;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.cart.dto.UpdateCartItemRequest;

public interface CartService {

    CartResponse view(Long customerId, String couponCode);

    CartResponse addItem(Long customerId, AddCartItemRequest request);

    CartResponse updateQuantity(Long customerId, Long productId, UpdateCartItemRequest request);

    CartResponse removeItem(Long customerId, Long productId);

    void clear(Long customerId);
}
