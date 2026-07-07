package com.dmg.hkecom.inventory;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InventoryControllerIntegrationTest extends IntegrationTestBase {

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
    private InventoryService inventoryService;

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("inv-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String staffToken(Warehouse warehouse) {
        User staff = userRepository.save(User.builder().email("staff-" + warehouse.getId() + "@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Staff")
                .role(Role.WAREHOUSE_STAFF).warehouse(warehouse).build());
        return jwtService.generateToken(staff.getEmail(), staff.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder().email("inv-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    private Product createProduct(Category category) {
        return productRepository.save(Product.builder().sku("SKU-" + System.nanoTime()).name("Widget")
                .price(BigDecimal.TEN).category(category).active(true).build());
    }

    @Test
    void adminCanAdjustStockInAnyWarehouse() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":100,"reason":"Initial stock"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(100))
                .andExpect(jsonPath("$.available").value(100));
    }

    @Test
    void ownWarehouseStaffCanAdjustStock() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + staffToken(warehouse))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":20,"reason":"Restock"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void otherWarehouseStaffCannotAdjustStock() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        Warehouse otherWarehouse = warehouseRepository.save(Warehouse.builder().name("Other").build());

        mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + staffToken(otherWarehouse))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":20,"reason":"Restock"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotAdjustStock() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":20,"reason":"Restock"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void adjustRejectsNegativeResultingStock() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":-5,"reason":"Bad adjustment"}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void lowStockReportReturnsItemsAtOrBelowThreshold() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId()).warehouseId(warehouse.getId())
                .onHand(1).lowStockThreshold(5).build());

        mockMvc.perform(get("/api/v1/inventory/warehouses/" + warehouse.getId() + "/low-stock")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void ledgerEndpointIsAdminOnlyAndReturnsEntries() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        String adminToken = adminToken();

        String createResponse = mockMvc.perform(post("/api/v1/inventory/warehouses/" + warehouse.getId() + "/products/" + product.getId() + "/adjust")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantityChange":10,"reason":"Initial"}
                                """))
                .andReturn().getResponse().getContentAsString();
        long inventoryItemId = ((Number) com.jayway.jsonpath.JsonPath.read(createResponse, "$.id")).longValue();

        mockMvc.perform(get("/api/v1/inventory/items/" + inventoryItemId + "/ledger")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("ADJUSTMENT"));

        mockMvc.perform(get("/api/v1/inventory/items/" + inventoryItemId + "/ledger")
                        .header("Authorization", "Bearer " + staffToken(warehouse)))
                .andExpect(status().isForbidden());
    }

    @Test
    void productAvailabilityEndpointReflectsInventoryLive() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId()).warehouseId(warehouse.getId())
                .onHand(42).build());

        mockMvc.perform(get("/api/v1/products/" + product.getId() + "/availability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(42));
    }

    @Test
    void concurrentReservationsNeverOversell() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product product = createProduct(category);
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        InventoryItem stockItem = inventoryItemRepository.save(InventoryItem.builder()
                .productId(product.getId()).warehouseId(warehouse.getId()).onHand(2).build());

        int threadCount = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    inventoryService.reserve(List.of(new ReservationRequestLine(product.getId(), 1)));
                    successCount.incrementAndGet();
                } catch (InsufficientStockException ex) {
                    failureCount.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        readyLatch.await();
        startLatch.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(2);
        assertThat(failureCount.get()).isEqualTo(4);

        InventoryItem finalState = inventoryItemRepository.findById(stockItem.getId()).orElseThrow();
        assertThat(finalState.getReserved()).isEqualTo(2);
        assertThat(finalState.getOnHand()).isEqualTo(2);
    }
}
