package com.dmg.hkecom.cart;

import com.dmg.hkecom.cart.dto.AddCartItemRequest;
import com.dmg.hkecom.cart.dto.CartItemResponse;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.cart.dto.UpdateCartItemRequest;
import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.pricing.PricingBreakdown;
import com.dmg.hkecom.pricing.PricingLineRequest;
import com.dmg.hkecom.pricing.PricingLineResult;
import com.dmg.hkecom.pricing.PricingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final ProductService productService;
    private final InventoryService inventoryService;
    private final PricingService pricingService;
    private final int maxQuantityPerLine;

    CartServiceImpl(CartRepository cartRepository,
                     ProductService productService,
                     InventoryService inventoryService,
                     PricingService pricingService,
                     @Value("${app.cart.max-quantity-per-line}") int maxQuantityPerLine) {
        this.cartRepository = cartRepository;
        this.productService = productService;
        this.inventoryService = inventoryService;
        this.pricingService = pricingService;
        this.maxQuantityPerLine = maxQuantityPerLine;
    }

    @Override
    @Transactional(readOnly = true)
    public CartResponse view(Long customerId, String couponCode) {
        Optional<Cart> cartOpt = cartRepository.findByCustomerIdWithItems(customerId);
        if (cartOpt.isEmpty()) {
            PricingBreakdown empty = pricingService.price(List.of(), couponCode, customerId);
            return toResponse(null, List.of(), empty);
        }
        return buildResponse(cartOpt.get(), couponCode);
    }

    @Override
    @Transactional
    public CartResponse addItem(Long customerId, AddCartItemRequest request) {
        ProductResponse product = productService.get(request.productId());
        if (!product.active()) {
            throw new BusinessRuleException("Cannot add an inactive product to the cart");
        }

        Cart cart = cartRepository.findByCustomerIdWithItems(customerId)
                .orElseGet(() -> cartRepository.save(Cart.builder().customerId(customerId).build()));

        Optional<CartItem> existing = cart.getItems().stream()
                .filter(item -> item.getProductId().equals(request.productId()))
                .findFirst();

        if (existing.isPresent()) {
            CartItem item = existing.get();
            int newQuantity = item.getQuantity() + request.quantity();
            requireWithinMaxQuantity(newQuantity);
            item.setQuantity(newQuantity);
        } else {
            requireWithinMaxQuantity(request.quantity());
            CartItem newItem = CartItem.builder()
                    .cart(cart)
                    .productId(request.productId())
                    .quantity(request.quantity())
                    .priceAtAdd(product.price())
                    .build();
            cart.getItems().add(newItem);
        }
        cart.setUpdatedAt(Instant.now());
        cartRepository.save(cart);
        return view(customerId, null);
    }

    @Override
    @Transactional
    public CartResponse updateQuantity(Long customerId, Long productId, UpdateCartItemRequest request) {
        requireWithinMaxQuantity(request.quantity());
        Cart cart = cartRepository.findByCustomerIdWithItems(customerId)
                .orElseThrow(() -> NotFoundException.of("Cart", customerId));
        CartItem item = cart.getItems().stream()
                .filter(i -> i.getProductId().equals(productId))
                .findFirst()
                .orElseThrow(() -> NotFoundException.of("CartItem", productId));
        item.setQuantity(request.quantity());
        cart.setUpdatedAt(Instant.now());
        cartRepository.save(cart);
        return view(customerId, null);
    }

    @Override
    @Transactional
    public CartResponse removeItem(Long customerId, Long productId) {
        Cart cart = cartRepository.findByCustomerIdWithItems(customerId)
                .orElseThrow(() -> NotFoundException.of("Cart", customerId));
        boolean removed = cart.getItems().removeIf(item -> item.getProductId().equals(productId));
        if (!removed) {
            throw NotFoundException.of("CartItem", productId);
        }
        cart.setUpdatedAt(Instant.now());
        cartRepository.save(cart);
        return view(customerId, null);
    }

    @Override
    @Transactional
    public void clear(Long customerId) {
        cartRepository.findByCustomerIdWithItems(customerId).ifPresent(cart -> {
            cart.getItems().clear();
            cart.setUpdatedAt(Instant.now());
            cartRepository.save(cart);
        });
    }

    private void requireWithinMaxQuantity(int quantity) {
        if (quantity > maxQuantityPerLine) {
            throw new BusinessRuleException(
                    "Quantity exceeds the maximum allowed per line (%d)".formatted(maxQuantityPerLine));
        }
    }

    private CartResponse buildResponse(Cart cart, String couponCode) {
        List<ProductResponse> products = new ArrayList<>();
        List<Integer> availabilities = new ArrayList<>();
        List<PricingLineRequest> pricingLines = new ArrayList<>();

        for (CartItem item : cart.getItems()) {
            ProductResponse product = productService.get(item.getProductId());
            products.add(product);
            availabilities.add(inventoryService.totalAvailability(item.getProductId()));
            pricingLines.add(new PricingLineRequest(item.getProductId(), product.categoryId(), product.price(), item.getQuantity()));
        }

        PricingBreakdown breakdown = pricingService.price(pricingLines, couponCode, cart.getCustomerId());

        List<CartItemResponse> itemResponses = new ArrayList<>();
        for (int i = 0; i < cart.getItems().size(); i++) {
            CartItem item = cart.getItems().get(i);
            ProductResponse product = products.get(i);
            int available = availabilities.get(i);
            PricingLineResult lineResult = breakdown.lines().get(i);

            List<CartLineFlag> flags = new ArrayList<>();
            if (!product.active()) {
                flags.add(CartLineFlag.PRODUCT_INACTIVE);
            }
            if (product.price().compareTo(item.getPriceAtAdd()) != 0) {
                flags.add(CartLineFlag.PRICE_CHANGED);
            }
            if (available < item.getQuantity()) {
                flags.add(CartLineFlag.OUT_OF_STOCK);
            }

            itemResponses.add(new CartItemResponse(item.getProductId(), product.categoryId(), product.name(), product.sku(),
                    item.getQuantity(), item.getPriceAtAdd(), product.price(), lineResult.lineSubtotal(),
                    lineResult.discountAmount(), lineResult.appliedDiscountName(), lineResult.taxAmount(),
                    lineResult.lineTotal(), flags));
        }

        return toResponse(cart.getId(), itemResponses, breakdown);
    }

    private CartResponse toResponse(Long cartId, List<CartItemResponse> items, PricingBreakdown breakdown) {
        return new CartResponse(cartId, items, breakdown.subtotal(), breakdown.totalDiscount(), breakdown.totalTax(),
                breakdown.appliedCouponCode(), breakdown.couponDiscount(), breakdown.grandTotal());
    }
}
