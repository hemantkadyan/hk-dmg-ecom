package com.dmg.hkecom.checkout;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.cart.Cart;
import com.dmg.hkecom.cart.CartItem;
import com.dmg.hkecom.cart.CartRepository;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.fulfillment.FulfillmentAssignment;
import com.dmg.hkecom.fulfillment.FulfillmentAssignmentRepository;
import com.dmg.hkecom.fulfillment.FulfillmentStatus;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.order.Order;
import com.dmg.hkecom.order.OrderRepository;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.OrderStatusHistory;
import com.dmg.hkecom.order.OrderStatusHistoryRepository;
import com.dmg.hkecom.payment.Payment;
import com.dmg.hkecom.payment.PaymentRepository;
import com.dmg.hkecom.payment.PaymentStatus;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderCancellationIntegrationTest extends IntegrationTestBase {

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
    private OrderRepository orderRepository;
    @Autowired
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private FulfillmentAssignmentRepository assignmentRepository;

    private static final String GOOD_CARD = "4111111111111111";

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    @Test
    void cancellingAfterCheckoutReleasesStockAndRefundsPayment() throws Exception {
        User user = customer("cancel-flow@example.com");
        Category category = categoryRepository.save(Category.builder().name("Cancel-Cat").build());
        Product product = productRepository.save(Product.builder().sku("SKU-CANCEL-1").name("Widget")
                .price(new BigDecimal("40.00")).category(category).active(true).build());
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Cancel-WH").build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId()).warehouseId(warehouse.getId()).onHand(10).build());
        Cart cart = cartRepository.save(Cart.builder().customerId(user.getId()).build());
        cart.getItems().add(CartItem.builder().cart(cart).productId(product.getId()).quantity(2).priceAtAdd(product.getPrice()).build());
        cartRepository.save(cart);
        String token = tokenFor(user);

        String checkoutResponse = mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", "key-cancel-flow-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shippingAddress":"123 Main St","couponCode":null,"cardNumber":"%s"}
                                """.formatted(GOOD_CARD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(checkoutResponse, "$.id")).longValue();
        long paymentId = ((Number) JsonPath.read(checkoutResponse, "$.paymentId")).longValue();

        InventoryItem afterCheckout = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(afterCheckout.getReserved()).isEqualTo(2);

        awaitAssignmentsForOrder(orderId);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        InventoryItem afterCancel = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(afterCancel.getReserved()).isEqualTo(0);
        assertThat(afterCancel.getOnHand()).isEqualTo(10);

        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);

        List<FulfillmentAssignment> assignments = assignmentRepository.findByOrderId(orderId);
        assertThat(assignments).allMatch(a -> a.getStatus() == FulfillmentStatus.CANCELLED);
    }

    @Test
    void otherCustomerCannotCancelSomeoneElsesOrder() throws Exception {
        User owner = customer("cancel-owner@example.com");
        User intruder = customer("cancel-intruder@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.PLACED)
                .idempotencyKey("key-cancel-rbac-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(OrderStatus.PLACED).actorEmail("system").build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + tokenFor(intruder)))
                .andExpect(status().isForbidden());
    }

    @Test
    void cancellingAPackedOrderIsRejected() throws Exception {
        User owner = customer("cancel-packed@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.PACKED)
                .idempotencyKey("key-cancel-packed-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(OrderStatus.PACKED).actorEmail("system").build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void doubleCancelIsRejectedOnSecondAttempt() throws Exception {
        User owner = customer("cancel-double@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.PLACED)
                .idempotencyKey("key-cancel-double-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(OrderStatus.PLACED).actorEmail("system").build());
        String token = tokenFor(owner);

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void adminCanCancelAnyCustomersOrder() throws Exception {
        User owner = customer("cancel-admin-target@example.com");
        User admin = userRepository.save(User.builder().email("cancel-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.PLACED)
                .idempotencyKey("key-cancel-admin-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(OrderStatus.PLACED).actorEmail("system").build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/cancel")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancellingUnknownOrderIsForbiddenForCustomer() throws Exception {
        mockMvc.perform(post("/api/v1/orders/999999/cancel")
                        .header("Authorization", "Bearer " + tokenFor(customer("cancel-unknown@example.com"))))
                .andExpect(status().isForbidden());
    }

    private void awaitAssignmentsForOrder(long orderId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (!assignmentRepository.findByOrderId(orderId).isEmpty()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for fulfillment routing to create assignments");
    }
}
