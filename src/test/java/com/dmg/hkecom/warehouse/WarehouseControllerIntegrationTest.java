package com.dmg.hkecom.warehouse;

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

class WarehouseControllerIntegrationTest extends IntegrationTestBase {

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

    private String adminToken() {
        User admin = userRepository.save(User.builder()
                .email("wh-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Admin")
                .role(Role.ADMIN)
                .build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder()
                .email("wh-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Customer")
                .role(Role.CUSTOMER)
                .build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void allEndpointsRequireAdminRole() throws Exception {
        String token = customerToken();
        mockMvc.perform(get("/api/v1/warehouses").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Main","address":"123 St"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesAndDuplicateNameIsRejected() throws Exception {
        String token = adminToken();

        mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Main","address":"123 St"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"main","address":"456 Ave"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void adminUpdatesDeactivatesAndReactivatesWarehouse() throws Exception {
        String token = adminToken();
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").address("Addr").build());

        mockMvc.perform(put("/api/v1/warehouses/" + warehouse.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Main Depot","address":"New Addr"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Main Depot"));

        mockMvc.perform(delete("/api/v1/warehouses/" + warehouse.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/warehouses/" + warehouse.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/v1/warehouses/" + warehouse.getId() + "/activate")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/warehouses/" + warehouse.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void adminListsWarehouses() throws Exception {
        String token = adminToken();
        warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(get("/api/v1/warehouses").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void getUnknownWarehouseReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/warehouses/999999")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminCreatesStaffBoundToWarehouse() throws Exception {
        String token = adminToken();
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/warehouses/" + warehouse.getId() + "/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"staff@example.com","password":"password123","fullName":"Staff Member"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("WAREHOUSE_STAFF"))
                .andExpect(jsonPath("$.warehouseId").value(warehouse.getId()));
    }

    @Test
    void createStaffRejectsUnknownWarehouse() throws Exception {
        String token = adminToken();

        mockMvc.perform(post("/api/v1/warehouses/999999/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"staff@example.com","password":"password123","fullName":"Staff Member"}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void createStaffRejectsDuplicateEmail() throws Exception {
        String token = adminToken();
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());
        userRepository.save(User.builder()
                .email("dupstaff@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Existing")
                .role(Role.CUSTOMER)
                .build());

        mockMvc.perform(post("/api/v1/warehouses/" + warehouse.getId() + "/staff")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"dupstaff@example.com","password":"password123","fullName":"Staff"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void createStaffRequiresAdminRole() throws Exception {
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Main").build());

        mockMvc.perform(post("/api/v1/warehouses/" + warehouse.getId() + "/staff")
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"staff2@example.com","password":"password123","fullName":"Staff"}
                                """))
                .andExpect(status().isForbidden());
    }
}
