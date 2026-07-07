package com.dmg.hkecom.pricing;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TaxClassControllerIntegrationTest extends IntegrationTestBase {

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
    private TaxClassRepository taxClassRepository;
    @Autowired
    private TaxService taxService;

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("tax-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder().email("tax-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void allEndpointsRequireAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/tax-classes").header("Authorization", "Bearer " + customerToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesAndDuplicateNameIsRejected() throws Exception {
        String token = adminToken();

        mockMvc.perform(post("/api/v1/tax-classes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Standard","rate":0.18}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rate").value(0.18));

        mockMvc.perform(post("/api/v1/tax-classes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"standard","rate":0.05}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void adminUpdatesAndDeletesTaxClass() throws Exception {
        String token = adminToken();
        TaxClass taxClass = taxClassRepository.save(TaxClass.builder().name("Standard").rate(new BigDecimal("0.18")).build());

        mockMvc.perform(put("/api/v1/tax-classes/" + taxClass.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Reduced","rate":0.05}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Reduced"));

        mockMvc.perform(delete("/api/v1/tax-classes/" + taxClass.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminListsAndGetsTaxClass() throws Exception {
        String token = adminToken();
        TaxClass taxClass = taxClassRepository.save(TaxClass.builder().name("Standard").rate(new BigDecimal("0.18")).build());

        mockMvc.perform(get("/api/v1/tax-classes").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(get("/api/v1/tax-classes/" + taxClass.getId()).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Standard"));
    }

    @Test
    void getUnknownTaxClassReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/tax-classes/999999").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteBlockedWhenAssignedToCategory() throws Exception {
        String token = adminToken();
        TaxClass taxClass = taxClassRepository.save(TaxClass.builder().name("Standard").rate(new BigDecimal("0.18")).build());
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());

        String assignBody = """
                {"taxClassId":%d}
                """.formatted(taxClass.getId());
        mockMvc.perform(put("/api/v1/tax-classes/categories/" + category.getId() + "/assignment")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assignBody))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/tax-classes/" + taxClass.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/api/v1/tax-classes/categories/" + category.getId() + "/assignment")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/tax-classes/" + taxClass.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void assignRejectsUnknownCategory() throws Exception {
        String token = adminToken();
        TaxClass taxClass = taxClassRepository.save(TaxClass.builder().name("Standard").rate(new BigDecimal("0.18")).build());

        mockMvc.perform(put("/api/v1/tax-classes/categories/999999/assignment")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"taxClassId":%d}
                                """.formatted(taxClass.getId())))
                .andExpect(status().isNotFound());
    }

    @Test
    void assignRejectsUnknownTaxClass() throws Exception {
        String token = adminToken();
        Category category = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(put("/api/v1/tax-classes/categories/" + category.getId() + "/assignment")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"taxClassId":999999}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void calculateTaxUsesAssignedRateThenFallsBackToDefault() {
        Category taxedCategory = categoryRepository.save(Category.builder().name("Electronics").build());
        Category untaxedCategory = categoryRepository.save(Category.builder().name("Books").build());
        TaxClass taxClass = taxClassRepository.save(TaxClass.builder().name("Reduced").rate(new BigDecimal("0.05")).build());
        taxService.assignCategoryTax(taxedCategory.getId(), taxClass.getId());

        BigDecimal taxedResult = taxService.calculateTax(taxedCategory.getId(), new BigDecimal("100.00"));
        BigDecimal defaultResult = taxService.calculateTax(untaxedCategory.getId(), new BigDecimal("100.00"));

        assertThat(taxedResult).isEqualByComparingTo("5.00");
        assertThat(defaultResult).isEqualByComparingTo("18.00");
    }
}
