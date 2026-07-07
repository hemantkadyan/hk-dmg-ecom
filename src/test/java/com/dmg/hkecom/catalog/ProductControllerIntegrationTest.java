package com.dmg.hkecom.catalog;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import com.jayway.jsonpath.JsonPath;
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

class ProductControllerIntegrationTest extends IntegrationTestBase {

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

    private String adminToken() {
        User admin = userRepository.save(User.builder()
                .email("prod-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Admin")
                .role(Role.ADMIN)
                .build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder()
                .email("prod-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Customer")
                .role(Role.CUSTOMER)
                .build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void createRequiresAdminRole() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Phone","description":"d","price":100.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesProductAndDuplicateSkuIsRejected() throws Exception {
        String token = adminToken();
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Phone","description":"d","price":100.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"sku-1","name":"Phone 2","description":"d","price":50.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andExpect(status().isConflict());
    }

    @Test
    void adminUpdatesProductFields() throws Exception {
        String token = adminToken();
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product existing = productRepository.save(Product.builder().sku("OLD-SKU").name("Old Name")
                .price(BigDecimal.ONE).category(category).active(true).build());

        mockMvc.perform(put("/api/v1/products/" + existing.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"NEW-SKU","name":"New Name","description":"updated","price":75.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("NEW-SKU"))
                .andExpect(jsonPath("$.name").value("New Name"));
    }

    @Test
    void updateRequiresAdminRole() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product existing = productRepository.save(Product.builder().sku("SKU-1").name("Name")
                .price(BigDecimal.ONE).category(category).active(true).build());

        mockMvc.perform(put("/api/v1/products/" + existing.getId())
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Name","description":null,"price":1.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    void publicSearchFiltersByNameCategoryAndPriceRangeAndHidesInactive() throws Exception {
        Category electronics = categoryRepository.save(Category.builder().name("Electronics").build());
        Category clothing = categoryRepository.save(Category.builder().name("Clothing").build());
        productRepository.save(Product.builder().sku("P1").name("Smartphone").price(new BigDecimal("500.00")).category(electronics).active(true).build());
        productRepository.save(Product.builder().sku("P2").name("Laptop").price(new BigDecimal("1200.00")).category(electronics).active(true).build());
        productRepository.save(Product.builder().sku("P3").name("Shirt").price(new BigDecimal("30.00")).category(clothing).active(true).build());
        productRepository.save(Product.builder().sku("P4").name("Discontinued Phone").price(new BigDecimal("10.00")).category(electronics).active(false).build());

        mockMvc.perform(get("/api/v1/products")
                        .param("categoryId", String.valueOf(electronics.getId()))
                        .param("minPrice", "100")
                        .param("maxPrice", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("P1"));

        mockMvc.perform(get("/api/v1/products").param("name", "phone"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("P1"));
    }

    @Test
    void searchRejectsUnsupportedSortField() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("sort", "unknownField"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void publicDetailIsVisibleEvenWhenInactive() throws Exception {
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        Product inactive = productRepository.save(Product.builder().sku("INACTIVE-1").name("Old Phone")
                .price(BigDecimal.TEN).category(category).active(false).build());

        mockMvc.perform(get("/api/v1/products/" + inactive.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void deleteSoftDeletesAndActivateRestores() throws Exception {
        String token = adminToken();
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        String createResponse = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-9","name":"Tablet","description":"d","price":300.00,"categoryId":%d}
                                """.formatted(category.getId())))
                .andReturn().getResponse().getContentAsString();
        long productId = ((Number) JsonPath.read(createResponse, "$.id")).longValue();

        mockMvc.perform(delete("/api/v1/products/" + productId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/products").param("name", "Tablet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(post("/api/v1/products/" + productId + "/activate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/products").param("name", "Tablet"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void categoryWithProductsCannotBeDeleted() throws Exception {
        String token = adminToken();
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());
        productRepository.save(Product.builder().sku("SKU-X").name("X").price(BigDecimal.ONE).category(category).active(true).build());

        mockMvc.perform(delete("/api/v1/categories/" + category.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
    }
}
