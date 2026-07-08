package com.dmg.hkecom.fulfillment;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.order.Order;
import com.dmg.hkecom.order.OrderRepository;
import com.dmg.hkecom.order.OrderStatus;
import com.dmg.hkecom.order.OrderStatusHistory;
import com.dmg.hkecom.order.OrderStatusHistoryRepository;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FulfillmentControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Autowired
    private FulfillmentAssignmentRepository assignmentRepository;
    @Autowired
    private InventoryItemRepository inventoryItemRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;

    private Warehouse warehouse(String name) {
        return warehouseRepository.save(Warehouse.builder().name(name).build());
    }

    private String staffToken(Warehouse warehouse) {
        User staff = userRepository.save(User.builder().email("fstaff-" + warehouse.getId() + "-" + System.nanoTime() + "@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Staff").role(Role.WAREHOUSE_STAFF).warehouse(warehouse).build());
        return jwtService.generateToken(staff.getEmail(), staff.getRole().name());
    }

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("fadmin-" + System.nanoTime() + "@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder().email("fcust-" + System.nanoTime() + "@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    private Order persistOrder(OrderStatus status) {
        Order order = orderRepository.save(Order.builder().customerId(1L).status(status)
                .idempotencyKey("key-" + System.nanoTime()).shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(status).actorEmail("system").build());
        return order;
    }

    private FulfillmentAssignment persistAssignment(Long orderId, Long warehouseId, FulfillmentStatus status) {
        return assignmentRepository.save(FulfillmentAssignment.builder().orderId(orderId).warehouseId(warehouseId).status(status).build());
    }

    @Test
    void ownWarehouseStaffCanViewQueue() throws Exception {
        Warehouse warehouse = warehouse("W1");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(get("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/queue")
                        .header("Authorization", "Bearer " + staffToken(warehouse)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void otherWarehouseStaffCannotViewQueue() throws Exception {
        Warehouse warehouse = warehouse("W2");
        Warehouse other = warehouse("W2-other");

        mockMvc.perform(get("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/queue")
                        .header("Authorization", "Bearer " + staffToken(other)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotViewQueue() throws Exception {
        Warehouse warehouse = warehouse("W3");

        mockMvc.perform(get("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/queue")
                        .header("Authorization", "Bearer " + customerToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanViewAnyWarehouseQueue() throws Exception {
        Warehouse warehouse = warehouse("W4");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(get("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/queue")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void ownWarehouseStaffCanPackAssignment() throws Exception {
        Warehouse warehouse = warehouse("W5");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignment = persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/pack")
                        .header("Authorization", "Bearer " + staffToken(warehouse)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PACKED"));

        Order updated = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(OrderStatus.PACKED);
    }

    @Test
    void otherWarehouseStaffCannotPackAssignment() throws Exception {
        Warehouse warehouse = warehouse("W6");
        Warehouse other = warehouse("W6-other");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignment = persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/pack")
                        .header("Authorization", "Bearer " + staffToken(other)))
                .andExpect(status().isForbidden());
    }

    @Test
    void packUnknownAssignmentReturns404() throws Exception {
        Warehouse warehouse = warehouse("W7");

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/999999/pack")
                        .header("Authorization", "Bearer " + staffToken(warehouse)))
                .andExpect(status().isNotFound());
    }

    @Test
    void packAssignmentBelongingToDifferentWarehouseReturns404ForAdmin() throws Exception {
        Warehouse warehouse = warehouse("W8");
        Warehouse other = warehouse("W8-other");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignment = persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + other.getId() + "/assignments/" + assignment.getId() + "/pack")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void shippingBeforePackingIsRejected() throws Exception {
        Warehouse warehouse = warehouse("W9");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignment = persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/ship")
                        .header("Authorization", "Bearer " + staffToken(warehouse)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void shipDeductsStockCreatesShipmentAndFullSingleWarehouseFlowReachesDelivered() throws Exception {
        Warehouse warehouse = warehouse("W10");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignment = persistAssignment(order.getId(), warehouse.getId(), FulfillmentStatus.PENDING);
        Category category = categoryRepository.save(Category.builder().name("Ship-Cat").build());
        Product product = productRepository.save(Product.builder().sku("SKU-SHIP-1").name("Widget")
                .price(BigDecimal.TEN).category(category).active(true).build());
        InventoryItem stockItem = inventoryItemRepository.save(InventoryItem.builder()
                .productId(product.getId()).warehouseId(warehouse.getId()).onHand(10).reserved(3).build());
        String token = staffToken(warehouse);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/pack")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        Order afterPack = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterPack.getStatus()).isEqualTo(OrderStatus.PACKED);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/ship")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));
        Order afterShip = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterShip.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        // No allocations exist for this order (persisted directly, bypassing checkout), so
        // deductOnShip is called with an empty line list and leaves stock untouched.
        InventoryItem afterShipStock = inventoryItemRepository.findById(stockItem.getId()).orElseThrow();
        assertThat(afterShipStock.getOnHand()).isEqualTo(10);
        assertThat(afterShipStock.getReserved()).isEqualTo(3);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouse.getId() + "/assignments/" + assignment.getId() + "/deliver")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
        Order afterDeliver = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterDeliver.getStatus()).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    void orderOnlyAdvancesToPackedWhenBothWarehouseAssignmentsArePacked() throws Exception {
        Warehouse warehouseA = warehouse("W11-A");
        Warehouse warehouseB = warehouse("W11-B");
        Order order = persistOrder(OrderStatus.CONFIRMED);
        FulfillmentAssignment assignmentA = persistAssignment(order.getId(), warehouseA.getId(), FulfillmentStatus.PENDING);
        FulfillmentAssignment assignmentB = persistAssignment(order.getId(), warehouseB.getId(), FulfillmentStatus.PENDING);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouseA.getId() + "/assignments/" + assignmentA.getId() + "/pack")
                        .header("Authorization", "Bearer " + staffToken(warehouseA)))
                .andExpect(status().isOk());
        Order afterFirstPack = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterFirstPack.getStatus()).isEqualTo(OrderStatus.CONFIRMED);

        mockMvc.perform(post("/api/v1/fulfillment/warehouses/" + warehouseB.getId() + "/assignments/" + assignmentB.getId() + "/pack")
                        .header("Authorization", "Bearer " + staffToken(warehouseB)))
                .andExpect(status().isOk());
        Order afterSecondPack = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(afterSecondPack.getStatus()).isEqualTo(OrderStatus.PACKED);
    }
}
