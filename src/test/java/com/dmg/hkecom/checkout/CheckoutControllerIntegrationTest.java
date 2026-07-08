package com.dmg.hkecom.checkout;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.cart.CartItem;
import com.dmg.hkecom.cart.CartRepository;
import com.dmg.hkecom.cart.Cart;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.payment.SimulatedPaymentGateway;
import com.dmg.hkecom.pricing.Coupon;
import com.dmg.hkecom.pricing.CouponRedemption;
import com.dmg.hkecom.pricing.CouponRedemptionRepository;
import com.dmg.hkecom.pricing.CouponRepository;
import com.dmg.hkecom.pricing.DiscountType;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CheckoutControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private InventoryItemRepository inventoryItemRepository;
    @Autowired
    private CartRepository cartRepository;
    @Autowired
    private CouponRepository couponRepository;
    @Autowired
    private CouponRedemptionRepository couponRedemptionRepository;

    private static final String GOOD_CARD = "4111111111111111";

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private Product createProduct(BigDecimal price) {
        Category category = categoryRepository.save(Category.builder().name("Cat-" + System.nanoTime()).build());
        return productRepository.save(Product.builder().sku("SKU-" + System.nanoTime()).name("Widget")
                .price(price).category(category).active(true).build());
    }

    private void stock(Product product, int quantity) {
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("W-" + System.nanoTime()).build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId())
                .warehouseId(warehouse.getId()).onHand(quantity).build());
    }

    private void addToCart(User customer, Product product, int quantity) {
        Cart cart = cartRepository.findByCustomerIdWithItems(customer.getId())
                .orElseGet(() -> cartRepository.save(Cart.builder().customerId(customer.getId()).build()));
        cart.getItems().add(CartItem.builder().cart(cart).productId(product.getId())
                .quantity(quantity).priceAtAdd(product.getPrice()).build());
        cartRepository.save(cart);
    }

    private String checkoutBody(String couponCode, String cardNumber) {
        String coupon = couponCode == null ? "null" : "\"" + couponCode + "\"";
        return """
                {"shippingAddress":"123 Main St","couponCode":%s,"cardNumber":"%s"}
                """.formatted(coupon, cardNumber);
    }

    @Test
    void happyPathCheckoutCreatesOrderCapturesPaymentReservesStockAndClearsCart() throws Exception {
        User user = customer("happy@example.com");
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 20);
        addToCart(user, product, 2);

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-happy-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.paymentId").isNotEmpty())
                .andExpect(jsonPath("$.items[0].productId").value(product.getId()))
                .andExpect(jsonPath("$.grandTotal").isNotEmpty());

        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(stockItem.getReserved()).isEqualTo(2);

        assertThat(cartRepository.findByCustomerIdWithItems(user.getId()).orElseThrow().getItems()).isEmpty();
    }

    @Test
    void paymentDeclineRollsBackOrderReservationAndCart() throws Exception {
        User user = customer("decline@example.com");
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 20);
        addToCart(user, product, 2);

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-decline-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, SimulatedPaymentGateway.DECLINE_CARD_NUMBER)))
                .andExpect(status().isUnprocessableEntity());

        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(stockItem.getReserved()).isEqualTo(0);
        assertThat(cartRepository.findByCustomerIdWithItems(user.getId()).orElseThrow().getItems()).hasSize(1);
    }

    @Test
    void insufficientStockReturns409WithPerItemDetail() throws Exception {
        User user = customer("shortfall@example.com");
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 1);
        addToCart(user, product, 5);

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-shortfall-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("productId:" + product.getId()));
    }

    @Test
    void idempotentReplayReturnsSameOrderWithoutDuplication() throws Exception {
        User user = customer("replay@example.com");
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 20);
        addToCart(user, product, 1);

        String firstResponse = mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-replay-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long firstOrderId = ((Number) JsonPath.read(firstResponse, "$.id")).longValue();

        String secondResponse = mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-replay-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long secondOrderId = ((Number) JsonPath.read(secondResponse, "$.id")).longValue();

        assertThat(secondOrderId).isEqualTo(firstOrderId);
        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(stockItem.getReserved()).isEqualTo(1);
    }

    @Test
    void concurrentRequestsWithSameIdempotencyKeyOnlyOneSucceeds() throws Exception {
        User user = customer("racekey@example.com");
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 100);
        addToCart(user, product, 1);
        String token = tokenFor(user);

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger createdCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    int status = mockMvc.perform(post("/api/v1/checkout")
                                    .header("Authorization", "Bearer " + token)
                                    .header("Idempotency-Key", "key-race-1")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(checkoutBody(null, GOOD_CARD)))
                            .andReturn().getResponse().getStatus();
                    if (status == 201) {
                        createdCount.incrementAndGet();
                    } else {
                        conflictCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        readyLatch.await();
        startLatch.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(createdCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);
    }

    @Test
    void concurrentCheckoutsByDifferentCustomersOverScarceStockNeverOversell() throws Exception {
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 2);

        int threadCount = 5;
        List<User> customers = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            User user = customer("racestock" + i + "@example.com");
            addToCart(user, product, 1);
            customers.add(user);
        }

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);
        List<String> failureBodies = Collections.synchronizedList(new ArrayList<>());

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            User user = customers.get(i);
            String token = tokenFor(user);
            String key = "key-stock-race-" + i;
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    var response = mockMvc.perform(post("/api/v1/checkout")
                                    .header("Authorization", "Bearer " + token)
                                    .header("Idempotency-Key", key)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(checkoutBody(null, GOOD_CARD)))
                            .andReturn().getResponse();
                    if (response.getStatus() == 201) {
                        successCount.incrementAndGet();
                    } else {
                        failureCount.incrementAndGet();
                        if (response.getStatus() != 409) {
                            failureBodies.add(response.getStatus() + ": " + response.getContentAsString());
                        }
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        readyLatch.await();
        startLatch.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(failureBodies).as("failures other than the expected 409 insufficient-stock response").isEmpty();
        assertThat(successCount.get()).isEqualTo(2);
        assertThat(failureCount.get()).isEqualTo(3);

        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(stockItem.getReserved()).isEqualTo(2);
        assertThat(stockItem.getOnHand()).isEqualTo(2);
    }

    @Test
    void checkoutRollsBackEntirelyWhenCouponExhaustedAtRedemption() throws Exception {
        User user = customer("couponrace@example.com");
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 20);
        addToCart(user, product, 1);

        Coupon coupon = couponRepository.save(Coupon.builder().code("EXHAUSTED").type(DiscountType.PERCENTAGE)
                .value(new BigDecimal("0.10")).startsAt(Instant.now().minus(1, ChronoUnit.DAYS))
                .endsAt(Instant.now().plus(1, ChronoUnit.DAYS)).minOrderValue(BigDecimal.ZERO)
                .globalUsageLimit(1).active(true).build());
        couponRedemptionRepository.save(CouponRedemption.builder().couponId(coupon.getId()).customerId(999L).build());

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-coupon-race-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody("EXHAUSTED", GOOD_CARD)))
                .andExpect(status().isUnprocessableEntity());

        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(stockItem.getReserved()).isEqualTo(0);
        assertThat(cartRepository.findByCustomerIdWithItems(user.getId()).orElseThrow().getItems()).hasSize(1);
    }

    @Test
    void checkoutRequiresIdempotencyKeyHeader() throws Exception {
        User user = customer("noheader@example.com");
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 5);
        addToCart(user, product, 1);

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void checkoutRequiresCustomerRole() throws Exception {
        User admin = userRepository.save(User.builder().email("checkout-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());

        mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .header("Idempotency-Key", "key-admin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutBody(null, GOOD_CARD)))
                .andExpect(status().isForbidden());
    }
}
