package com.dmg.hkecom.user;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private User persist(String email, Role role) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName(email)
                .role(role)
                .build());
    }

    @Test
    void meRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void meReturnsOwnProfileForAuthenticatedCustomer() throws Exception {
        User customer = persist("customer@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customer@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void listUsersAllowedForAdmin() throws Exception {
        User admin = persist("admin@example.com", Role.ADMIN);
        persist("other@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void listUsersDeniedForCustomer() throws Exception {
        User customer = persist("customer2@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void listUsersDeniedForWarehouseStaff() throws Exception {
        User staff = persist("staff@example.com", Role.WAREHOUSE_STAFF);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + tokenFor(staff)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        User customer = persist("expired@example.com", Role.CUSTOMER);
        JwtService shortLivedJwtService = new JwtService(jwtSecret, -1);
        String expiredToken = shortLivedJwtService.generateToken(customer.getEmail(), customer.getRole().name());

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());
    }
}
