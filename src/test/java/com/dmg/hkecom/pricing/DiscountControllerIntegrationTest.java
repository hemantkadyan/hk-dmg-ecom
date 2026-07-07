package com.dmg.hkecom.pricing;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DiscountControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private DiscountRepository discountRepository;

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("disc-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder().email("disc-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void allEndpointsRequireAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/discounts").header("Authorization", "Bearer " + customerToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesInvalidWindowRejected() throws Exception {
        String token = adminToken();

        mockMvc.perform(post("/api/v1/discounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sale","type":"PERCENTAGE","value":0.20,"scope":"CATEGORY","scopeId":1,
                                 "startsAt":"2030-01-01T00:00:00Z","endsAt":"2020-01-01T00:00:00Z"}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void adminCreatesUpdatesAndDeletesDiscount() throws Exception {
        String token = adminToken();

        String createResponse = mockMvc.perform(post("/api/v1/discounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sale","type":"PERCENTAGE","value":0.20,"scope":"CATEGORY","scopeId":1,
                                 "startsAt":"2020-01-01T00:00:00Z","endsAt":"2030-01-01T00:00:00Z"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Sale"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) com.jayway.jsonpath.JsonPath.read(createResponse, "$.id")).longValue();

        mockMvc.perform(put("/api/v1/discounts/" + id)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bigger Sale","type":"PERCENTAGE","value":0.30,"scope":"CATEGORY","scopeId":1,
                                 "startsAt":"2020-01-01T00:00:00Z","endsAt":"2030-01-01T00:00:00Z"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bigger Sale"));

        mockMvc.perform(get("/api/v1/discounts/" + id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/discounts").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(delete("/api/v1/discounts/" + id).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void getUnknownDiscountReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/discounts/999999").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }
}
