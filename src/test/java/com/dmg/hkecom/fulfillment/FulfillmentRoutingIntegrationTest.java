package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.cart.Cart;
import com.dmg.hkecom.cart.CartItem;
import com.dmg.hkecom.cart.CartRepository;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.order.Order;
import com.dmg.hkecom.order.OrderRepository;
import com.dmg.hkecom.order.OrderStatus;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the real {@link OrderPlacedFulfillmentRoutingListener} — not a mock — actually
 * fires after checkout commits: it creates a per-warehouse fulfillment assignment and
 * advances the order from PLACED to CONFIRMED, all off the checkout request thread.
 */
class FulfillmentRoutingIntegrationTest extends IntegrationTestBase {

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
    private FulfillmentAssignmentRepository assignmentRepository;

    private static final String GOOD_CARD = "4111111111111111";

    @Test
    void checkoutRoutesOrderToWarehouseQueueAndConfirmsItAsynchronously() throws Exception {
        User user = userRepository.save(User.builder().email("routing@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        Category category = categoryRepository.save(Category.builder().name("Routing-Cat").build());
        Product product = productRepository.save(Product.builder().sku("SKU-ROUTE-1").name("Widget")
                .price(new BigDecimal("20.00")).category(category).active(true).build());
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Routing-WH").build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId()).warehouseId(warehouse.getId()).onHand(10).build());
        Cart cart = cartRepository.save(Cart.builder().customerId(user.getId()).build());
        cart.getItems().add(CartItem.builder().cart(cart).productId(product.getId()).quantity(1).priceAtAdd(product.getPrice()).build());
        cartRepository.save(cart);

        String response = mockMvc.perform(post("/api/v1/checkout")
                        .header("Authorization", "Bearer " + jwtService.generateToken(user.getEmail(), user.getRole().name()))
                        .header("Idempotency-Key", "key-routing-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"shippingAddress":"123 Main St","couponCode":null,"cardNumber":"%s"}
                                """.formatted(GOOD_CARD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(response, "$.id")).longValue();

        List<FulfillmentAssignment> assignments = awaitAssignmentsForOrder(orderId);

        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0).getWarehouseId()).isEqualTo(warehouse.getId());
        assertThat(assignments.get(0).getStatus()).isEqualTo(FulfillmentStatus.PENDING);

        Order order = orderRepository.findById(orderId).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
    }

    private List<FulfillmentAssignment> awaitAssignmentsForOrder(Long orderId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            List<FulfillmentAssignment> assignments = assignmentRepository.findByOrderId(orderId);
            if (!assignments.isEmpty()) {
                return assignments;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for fulfillment routing to create assignments");
    }
}
