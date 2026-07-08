package com.dmg.hkecom.audit;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditLogControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private AuditLogRepository auditLogRepository;

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private User admin() {
        return userRepository.save(User.builder().email("audit-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
    }

    private User customer() {
        return userRepository.save(User.builder().email("audit-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    @Test
    void adminCanSearchAuditLogWithFilters() throws Exception {
        auditLogRepository.save(AuditLog.builder().actorEmail("staff@example.com").action("ORDER_STATUS_CHANGED")
                .entityType("Order").entityId(5L).payload("{}").build());
        auditLogRepository.save(AuditLog.builder().actorEmail("admin2@example.com").action("STOCK_ADJUSTED")
                .entityType("InventoryItem").entityId(1L).payload("{}").build());

        mockMvc.perform(get("/api/v1/audit-log").param("entityType", "Order")
                        .header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].entityType").value("Order"));
    }

    @Test
    void customerCannotAccessAuditLog() throws Exception {
        mockMvc.perform(get("/api/v1/audit-log").header("Authorization", "Bearer " + tokenFor(customer())))
                .andExpect(status().isForbidden());
    }
}
