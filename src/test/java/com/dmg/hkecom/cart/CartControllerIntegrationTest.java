package com.dmg.hkecom.cart;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CartControllerIntegrationTest extends IntegrationTestBase {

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
    private ProductService productService;
    @Autowired
    private WarehouseRepository warehouseRepository;
    @Autowired
    private InventoryItemRepository inventoryItemRepository;

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("cart-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return tokenFor(admin);
    }

    private Product createProduct(BigDecimal price) {
        Category category = categoryRepository.save(Category.builder().name("Electronics-" + System.nanoTime()).build());
        return productRepository.save(Product.builder().sku("SKU-" + System.nanoTime()).name("Widget")
                .price(price).category(category).active(true).build());
    }

    private void stock(Product product, int quantity) {
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("W-" + System.nanoTime()).build());
        inventoryItemRepository.save(InventoryItem.builder().productId(product.getId())
                .warehouseId(warehouse.getId()).onHand(quantity).build());
    }

    @Test
    void adminCannotAccessCart() throws Exception {
        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void viewEmptyCartReturnsZeroedResponse() throws Exception {
        String token = tokenFor(customer("empty-cart@example.com"));

        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.grandTotal").value(0));
    }

    @Test
    void addUpdateRemoveAndClearFullFlow() throws Exception {
        String token = tokenFor(customer("flow@example.com"));
        Product product = createProduct(new BigDecimal("50.00"));
        stock(product, 20);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":2}
                                """.formatted(product.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].flags").isEmpty());

        // idempotent add increments quantity
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":1}
                                """.formatted(product.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(3));

        mockMvc.perform(put("/api/v1/cart/items/" + product.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":5}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(5));

        mockMvc.perform(delete("/api/v1/cart/items/" + product.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":1}
                                """.formatted(product.getId())))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void addRejectsInactiveProduct() throws Exception {
        String token = tokenFor(customer("inactive@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));
        product.setActive(false);
        productRepository.save(product);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":1}
                                """.formatted(product.getId())))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void addRejectsNonPositiveQuantity() throws Exception {
        String token = tokenFor(customer("badqty@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":0}
                                """.formatted(product.getId())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addRejectsQuantityExceedingMaxPerLine() throws Exception {
        String token = tokenFor(customer("maxqty@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":999}
                                """.formatted(product.getId())))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void otherCustomerCannotSeeOrModifyAnotherCustomersCart() throws Exception {
        String tokenA = tokenFor(customer("owner@example.com"));
        String tokenB = tokenFor(customer("intruder@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 20);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":2}
                                """.formatted(product.getId())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        mockMvc.perform(put("/api/v1/cart/items/" + product.getId())
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":1}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void viewFlagsOutOfStockWhenAvailabilityDropsBelowCartQuantity() throws Exception {
        String token = tokenFor(customer("stockflag@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 1);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":1}
                                """.formatted(product.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].flags").isEmpty());

        // Reduce stock below the cart quantity via a fresh adjustment (simulate a sellout elsewhere).
        InventoryItem stockItem = inventoryItemRepository.findByProductId(product.getId()).get(0);
        stockItem.setOnHand(0);
        inventoryItemRepository.save(stockItem);

        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].flags[0]").value("OUT_OF_STOCK"));
    }

    @Test
    void viewFlagsPriceChangedWhenProductPriceDiffersFromSnapshot() throws Exception {
        String token = tokenFor(customer("priceflag@example.com"));
        Product product = createProduct(new BigDecimal("10.00"));
        stock(product, 20);

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":%d,"quantity":1}
                                """.formatted(product.getId())))
                .andExpect(status().isOk());

        Product existing = productRepository.findById(product.getId()).orElseThrow();
        productService.update(product.getId(), new ProductRequest(existing.getSku(), existing.getName(),
                existing.getDescription(), new BigDecimal("15.00"), existing.getCategory().getId()));

        mockMvc.perform(get("/api/v1/cart").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].flags[0]").value("PRICE_CHANGED"));
    }
}
