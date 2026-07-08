package com.dmg.hkecom.returns;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReturnControllerIntegrationTest extends IntegrationTestBase {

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
    @Autowired
    private ReturnRequestRepository returnRequestRepository;

    private static final String GOOD_CARD = "4111111111111111";

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private User admin() {
        return userRepository.save(User.builder().email("return-admin-" + System.nanoTime() + "@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private long checkoutSingleItemOrder(User user, Product product, int quantity) throws Exception {
        Cart cart = cartRepository.save(Cart.builder().customerId(user.getId()).build());
        cart.getItems().add(CartItem.builder().cart(cart).productId(product.getId()).quantity(quantity).priceAtAdd(product.getPrice()).build());
        cartRepository.save(cart);

        String response = mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + tokenFor(user))
                        .header("Idempotency-Key", "key-return-" + System.nanoTime())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shippingAddress":"123 Main St","couponCode":null,"cardNumber":"%s"}
                                """.formatted(GOOD_CARD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private void advanceToDelivered(long orderId, Long warehouseId, String adminToken) throws Exception {
        long assignmentId = awaitAssignmentIdForOrder(orderId);
        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouseId + "/assignments/" + assignmentId + "/pack")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouseId + "/assignments/" + assignmentId + "/ship")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouseId + "/assignments/" + assignmentId + "/deliver")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private long awaitAssignmentIdForOrder(long orderId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            List<FulfillmentAssignment> assignments = assignmentRepository.findByOrderId(orderId);
            if (!assignments.isEmpty()) {
                return assignments.get(0).getId();
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for fulfillment routing to create an assignment");
    }

    @Test
    void fullReturnLifecycleRestocksAndRefundsAndMarksOrderReturned() throws Exception {
        User customer = customer("return-flow@example.com");
        User admin = admin();
        String adminToken = tokenFor(admin);
        Category category = categoryRepository.save(Category.builder().name("Return-Cat").build());
        Product product = productRepository.save(Product.builder().sku("SKU-RETURN-1").name("Widget")
                .price(new BigDecimal("40.00")).category(category).active(true).build());
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Return-WH").build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId()).warehouseId(warehouse.getId()).onHand(10).build());

        long orderId = checkoutSingleItemOrder(customer, product, 2);
        advanceToDelivered(orderId, warehouse.getId(), adminToken);

        InventoryItem afterDelivery = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(afterDelivery.getOnHand()).isEqualTo(8);

        String customerToken = tokenFor(customer);
        String requestBody = """
                {"items":[{"productId":%d,"quantity":2}],"reason":"no longer needed"}
                """.formatted(product.getId());
        String createResponse = mockMvc.perform(post("/api/v1/orders/" + orderId + "/returns")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andReturn().getResponse().getContentAsString();
        long returnId = ((Number) JsonPath.read(createResponse, "$.id")).longValue();

        mockMvc.perform(post("/api/v1/returns/" + returnId + "/approve")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(post("/api/v1/returns/" + returnId + "/receive")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"));

        InventoryItem afterReceive = inventoryItemRepository.findByProductId(product.getId()).get(0);
        assertThat(afterReceive.getOnHand()).isEqualTo(10);

        mockMvc.perform(post("/api/v1/returns/" + returnId + "/refund")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));

        Order order = orderRepository.findById(orderId).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.RETURNED);

        Payment payment = paymentRepository.findById(order.getPaymentId()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void otherCustomerCannotRequestReturnForSomeoneElsesOrder() throws Exception {
        User owner = customer("return-owner@example.com");
        User intruder = customer("return-intruder@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-rbac-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system").build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/returns")
                        .header("Authorization", "Bearer " + tokenFor(intruder))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"productId":1,"quantity":1}],"reason":null}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void requestRejectedWhenOrderNotYetDelivered() throws Exception {
        User owner = customer("return-notdelivered@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.SHIPPED)
                .idempotencyKey("key-return-notdelivered-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.PACKED).newStatus(OrderStatus.SHIPPED).actorEmail("system").build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/returns")
                        .header("Authorization", "Bearer " + tokenFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"productId":1,"quantity":1}],"reason":null}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void requestRejectedWhenReturnWindowExpired() throws Exception {
        User owner = customer("return-expired@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-expired-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system")
                .transitionedAt(Instant.now().minus(45, ChronoUnit.DAYS)).build());

        mockMvc.perform(post("/api/v1/orders/" + order.getId() + "/returns")
                        .header("Authorization", "Bearer " + tokenFor(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"productId":1,"quantity":1}],"reason":null}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void ownerCanListReturnsForOwnOrderAndAdminCanRejectOne() throws Exception {
        User owner = customer("return-order-list@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-order-list-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system").build());
        ReturnRequest returnRequest = ReturnRequest.builder().orderId(order.getId()).customerId(owner.getId())
                .status(ReturnStatus.REQUESTED).build();
        long returnId = saveDirect(returnRequest);

        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/returns")
                        .header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(returnId));

        mockMvc.perform(post("/api/v1/returns/" + returnId + "/reject")
                        .header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void onlyAdminCanApproveRejectReceiveRefund() throws Exception {
        User owner = customer("return-adminonly@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-adminonly-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system").build());
        ReturnRequest returnRequest = ReturnRequest.builder().orderId(order.getId()).customerId(owner.getId())
                .status(ReturnStatus.REQUESTED).build();
        returnRequest.getItems().add(ReturnItem.builder().returnRequest(returnRequest).productId(1L).quantity(1).build());
        long returnId = saveDirect(returnRequest);
        String customerToken = tokenFor(owner);

        mockMvc.perform(post("/api/v1/returns/" + returnId + "/approve").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/returns/" + returnId + "/reject").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/returns/" + returnId + "/receive").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/returns/" + returnId + "/refund").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());
    }

    private long saveDirect(ReturnRequest returnRequest) {
        return returnRequestRepository.save(returnRequest).getId();
    }

    @Test
    void customerCanViewOwnReturnButNotAnothers() throws Exception {
        User owner = customer("return-view-owner@example.com");
        User intruder = customer("return-view-intruder@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-view-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system").build());
        ReturnRequest returnRequest = ReturnRequest.builder().orderId(order.getId()).customerId(owner.getId())
                .status(ReturnStatus.REQUESTED).build();
        long returnId = saveDirect(returnRequest);

        mockMvc.perform(get("/api/v1/returns/" + returnId).header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/returns/" + returnId).header("Authorization", "Bearer " + tokenFor(intruder)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminListsAllReturnsAndCustomerListsOnlyOwn() throws Exception {
        User owner = customer("return-list-owner@example.com");
        User other = customer("return-list-other@example.com");
        Order order = orderRepository.save(Order.builder().customerId(owner.getId()).status(OrderStatus.DELIVERED)
                .idempotencyKey("key-return-list-1").shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(OrderStatus.SHIPPED).newStatus(OrderStatus.DELIVERED).actorEmail("system").build());
        saveDirect(ReturnRequest.builder().orderId(order.getId()).customerId(owner.getId()).status(ReturnStatus.REQUESTED).build());

        mockMvc.perform(get("/api/v1/returns").header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        mockMvc.perform(get("/api/v1/returns").header("Authorization", "Bearer " + tokenFor(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/v1/returns/admin").header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }
}
