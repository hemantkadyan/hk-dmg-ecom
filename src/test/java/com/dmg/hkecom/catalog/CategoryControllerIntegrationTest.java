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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CategoryControllerIntegrationTest extends IntegrationTestBase {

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

    private String adminToken() {
        User admin = userRepository.save(User.builder()
                .email("cat-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Admin")
                .role(Role.ADMIN)
                .build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder()
                .email("cat-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123"))
                .fullName("Customer")
                .role(Role.CUSTOMER)
                .build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void publicCanBrowseTreeListAndDetailWithoutAuth() throws Exception {
        Category root = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(get("/api/v1/categories/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Electronics"));

        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Electronics"));

        mockMvc.perform(get("/api/v1/categories/" + root.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Electronics"));
    }

    @Test
    void createRequiresAdminRole() throws Exception {
        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + customerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Electronics","parentId":null}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanCreateNestedCategoryAndDuplicateSiblingNameIsRejected() throws Exception {
        String token = adminToken();

        String rootResponse = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Electronics","parentId":null}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long rootId = ((Number) JsonPath.read(rootResponse, "$.id")).longValue();

        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Phones","parentId":%d}
                                """.formatted(rootId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(rootId));

        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"phones","parentId":%d}
                                """.formatted(rootId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void adminCanRenameAndReparentCategory() throws Exception {
        String token = adminToken();
        Category root = categoryRepository.save(Category.builder().name("Electronics").build());
        Category other = categoryRepository.save(Category.builder().name("Gadgets").build());
        Category child = categoryRepository.save(Category.builder().name("Phones").parent(root).build());

        mockMvc.perform(put("/api/v1/categories/" + child.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Smartphones","parentId":%d}
                                """.formatted(other.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Smartphones"))
                .andExpect(jsonPath("$.parentId").value(other.getId()));
    }

    @Test
    void reparentingUnderOwnDescendantIsRejected() throws Exception {
        String token = adminToken();
        Category a = categoryRepository.save(Category.builder().name("A").build());
        Category b = categoryRepository.save(Category.builder().name("B").parent(a).build());
        Category c = categoryRepository.save(Category.builder().name("C").parent(b).build());

        mockMvc.perform(put("/api/v1/categories/" + a.getId())
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A","parentId":%d}
                                """.formatted(c.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void deleteRequiresAdminRole() throws Exception {
        Category root = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(delete("/api/v1/categories/" + root.getId())
                        .header("Authorization", "Bearer " + customerToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteBlockedWhenChildrenExist() throws Exception {
        String token = adminToken();
        Category root = categoryRepository.save(Category.builder().name("Electronics").build());
        categoryRepository.save(Category.builder().name("Phones").parent(root).build());

        mockMvc.perform(delete("/api/v1/categories/" + root.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void deleteSucceedsForLeafCategory() throws Exception {
        String token = adminToken();
        Category root = categoryRepository.save(Category.builder().name("Electronics").build());

        mockMvc.perform(delete("/api/v1/categories/" + root.getId())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void getUnknownCategoryReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/categories/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

}
