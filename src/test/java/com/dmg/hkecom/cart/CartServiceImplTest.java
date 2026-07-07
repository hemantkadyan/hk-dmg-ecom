package com.dmg.hkecom.cart;

import com.dmg.hkecom.cart.dto.AddCartItemRequest;
import com.dmg.hkecom.cart.dto.CartResponse;
import com.dmg.hkecom.cart.dto.UpdateCartItemRequest;
import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.NotFoundException;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.pricing.PricingBreakdown;
import com.dmg.hkecom.pricing.PricingLineResult;
import com.dmg.hkecom.pricing.PricingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    private static final int MAX_QTY = 5;

    @Mock
    private CartRepository cartRepository;
    @Mock
    private ProductService productService;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private PricingService pricingService;

    private CartServiceImpl cartService;

    @BeforeEach
    void setUp() {
        cartService = new CartServiceImpl(cartRepository, productService, inventoryService, pricingService, MAX_QTY);
    }

    private ProductResponse product(Long id, Long categoryId, BigDecimal price, boolean active) {
        return new ProductResponse(id, "SKU-" + id, "Product " + id, null, price, categoryId, active);
    }

    private PricingBreakdown emptyBreakdown() {
        return new PricingBreakdown(List.of(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private PricingBreakdown singleLineBreakdown(Long productId, BigDecimal unitPrice, int quantity) {
        BigDecimal lineSubtotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
        PricingLineResult lineResult = new PricingLineResult(productId, unitPrice, quantity, lineSubtotal,
                BigDecimal.ZERO, null, BigDecimal.ZERO, lineSubtotal);
        return new PricingBreakdown(List.of(lineResult), lineSubtotal, BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, lineSubtotal);
    }

    @Test
    void viewReturnsEmptyResponseWhenNoCartExists() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.empty());
        when(pricingService.price(List.of(), null, 1L)).thenReturn(emptyBreakdown());

        CartResponse response = cartService.view(1L, null);

        assertThat(response.cartId()).isNull();
        assertThat(response.items()).isEmpty();
        assertThat(response.grandTotal()).isEqualByComparingTo("0");
    }

    @Test
    void viewFlagsOutOfStockPriceChangedAndInactiveLines() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem item = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(5).priceAtAdd(new BigDecimal("20.00")).build();
        cart.getItems().add(item);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));

        ProductResponse product = product(100L, 7L, new BigDecimal("25.00"), false);
        when(productService.get(100L)).thenReturn(product);
        when(inventoryService.totalAvailability(100L)).thenReturn(2);

        PricingLineResult lineResult = new PricingLineResult(100L, new BigDecimal("25.00"), 5,
                new BigDecimal("125.00"), BigDecimal.ZERO, null, new BigDecimal("22.50"), new BigDecimal("147.50"));
        PricingBreakdown breakdown = new PricingBreakdown(List.of(lineResult), new BigDecimal("125.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, new BigDecimal("22.50"), new BigDecimal("147.50"));
        when(pricingService.price(anyList(), eq(null), eq(1L))).thenReturn(breakdown);

        CartResponse response = cartService.view(1L, null);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).flags())
                .containsExactlyInAnyOrder(CartLineFlag.OUT_OF_STOCK, CartLineFlag.PRICE_CHANGED, CartLineFlag.PRODUCT_INACTIVE);
    }

    @Test
    void viewReportsNoFlagsForHealthyLine() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem item = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(2).priceAtAdd(new BigDecimal("10.00")).build();
        cart.getItems().add(item);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));

        ProductResponse product = product(100L, 7L, new BigDecimal("10.00"), true);
        when(productService.get(100L)).thenReturn(product);
        when(inventoryService.totalAvailability(100L)).thenReturn(50);

        PricingLineResult lineResult = new PricingLineResult(100L, new BigDecimal("10.00"), 2,
                new BigDecimal("20.00"), BigDecimal.ZERO, null, new BigDecimal("3.60"), new BigDecimal("23.60"));
        PricingBreakdown breakdown = new PricingBreakdown(List.of(lineResult), new BigDecimal("20.00"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, new BigDecimal("3.60"), new BigDecimal("23.60"));
        when(pricingService.price(anyList(), eq(null), eq(1L))).thenReturn(breakdown);

        CartResponse response = cartService.view(1L, null);

        assertThat(response.items().get(0).flags()).isEmpty();
    }

    @Test
    void addItemCreatesCartWhenNoneExists() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.empty());
        when(cartRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ProductResponse product = product(100L, 7L, new BigDecimal("10.00"), true);
        when(productService.get(100L)).thenReturn(product);
        when(pricingService.price(anyList(), any(), eq(1L))).thenReturn(emptyBreakdown());

        cartService.addItem(1L, new AddCartItemRequest(100L, 2));

        ArgumentCaptor<Cart> captor = ArgumentCaptor.forClass(Cart.class);
        verify(cartRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        Cart savedCart = captor.getAllValues().get(0);
        assertThat(savedCart.getCustomerId()).isEqualTo(1L);
        assertThat(savedCart.getItems()).hasSize(1);
        assertThat(savedCart.getItems().get(0).getProductId()).isEqualTo(100L);
        assertThat(savedCart.getItems().get(0).getQuantity()).isEqualTo(2);
    }

    private Cart cartWithNoItems() {
        return Cart.builder().id(1L).customerId(1L).build();
    }

    @Test
    void addItemIncrementsExistingLineIdempotently() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem existingItem = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(2).priceAtAdd(new BigDecimal("10.00")).build();
        cart.getItems().add(existingItem);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));
        ProductResponse product = product(100L, 7L, new BigDecimal("10.00"), true);
        when(productService.get(100L)).thenReturn(product);
        when(inventoryService.totalAvailability(100L)).thenReturn(50);
        when(pricingService.price(anyList(), any(), eq(1L))).thenReturn(singleLineBreakdown(100L, new BigDecimal("10.00"), 3));

        cartService.addItem(1L, new AddCartItemRequest(100L, 1));

        assertThat(cart.getItems()).hasSize(1);
        assertThat(cart.getItems().get(0).getQuantity()).isEqualTo(3);
    }

    @Test
    void addItemRejectsInactiveProduct() {
        ProductResponse inactive = product(100L, 7L, new BigDecimal("10.00"), false);
        when(productService.get(100L)).thenReturn(inactive);

        assertThatThrownBy(() -> cartService.addItem(1L, new AddCartItemRequest(100L, 1)))
                .isInstanceOf(BusinessRuleException.class);

        verify(cartRepository, never()).save(any());
    }

    @Test
    void addItemRejectsNewLineExceedingMaxQuantity() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cartWithNoItems()));
        ProductResponse product = product(100L, 7L, new BigDecimal("10.00"), true);
        when(productService.get(100L)).thenReturn(product);

        assertThatThrownBy(() -> cartService.addItem(1L, new AddCartItemRequest(100L, MAX_QTY + 1)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void addItemRejectsIncrementExceedingMaxQuantity() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem existingItem = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(MAX_QTY - 1).priceAtAdd(BigDecimal.TEN).build();
        cart.getItems().add(existingItem);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));
        ProductResponse product = product(100L, 7L, BigDecimal.TEN, true);
        when(productService.get(100L)).thenReturn(product);

        assertThatThrownBy(() -> cartService.addItem(1L, new AddCartItemRequest(100L, 2)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void updateQuantitySucceeds() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem item = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(1).priceAtAdd(BigDecimal.TEN).build();
        cart.getItems().add(item);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));
        ProductResponse product = product(100L, 7L, BigDecimal.TEN, true);
        when(productService.get(100L)).thenReturn(product);
        when(inventoryService.totalAvailability(100L)).thenReturn(50);
        when(pricingService.price(anyList(), any(), eq(1L))).thenReturn(singleLineBreakdown(100L, BigDecimal.TEN, 3));

        cartService.updateQuantity(1L, 100L, new UpdateCartItemRequest(3));

        assertThat(item.getQuantity()).isEqualTo(3);
    }

    @Test
    void updateQuantityRejectsExceedingMax() {
        assertThatThrownBy(() -> cartService.updateQuantity(1L, 100L, new UpdateCartItemRequest(MAX_QTY + 1)))
                .isInstanceOf(BusinessRuleException.class);

        verify(cartRepository, never()).findByCustomerIdWithItems(any());
    }

    @Test
    void updateQuantityRejectsUnknownCart() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.updateQuantity(1L, 100L, new UpdateCartItemRequest(2)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateQuantityRejectsItemNotInCart() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cartWithNoItems()));

        assertThatThrownBy(() -> cartService.updateQuantity(1L, 999L, new UpdateCartItemRequest(2)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void removeItemSucceeds() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem item = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(1).priceAtAdd(BigDecimal.TEN).build();
        cart.getItems().add(item);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(pricingService.price(anyList(), any(), eq(1L))).thenReturn(emptyBreakdown());

        cartService.removeItem(1L, 100L);

        assertThat(cart.getItems()).isEmpty();
    }

    @Test
    void removeItemRejectsUnknownCart() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.removeItem(1L, 100L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void removeItemRejectsItemNotInCart() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cartWithNoItems()));

        assertThatThrownBy(() -> cartService.removeItem(1L, 999L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void clearEmptiesExistingCart() {
        Cart cart = Cart.builder().id(1L).customerId(1L).build();
        CartItem item = CartItem.builder().id(10L).cart(cart).productId(100L).quantity(1).priceAtAdd(BigDecimal.TEN).build();
        cart.getItems().add(item);
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.of(cart));

        cartService.clear(1L);

        assertThat(cart.getItems()).isEmpty();
        ArgumentCaptor<Cart> captor = ArgumentCaptor.forClass(Cart.class);
        verify(cartRepository).save(captor.capture());
        assertThat(captor.getValue().getItems()).isEmpty();
    }

    @Test
    void clearIsNoOpWhenNoCartExists() {
        when(cartRepository.findByCustomerIdWithItems(1L)).thenReturn(Optional.empty());

        cartService.clear(1L);

        verify(cartRepository, never()).save(any());
    }
}
