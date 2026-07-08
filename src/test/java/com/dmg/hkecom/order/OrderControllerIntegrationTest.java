package com.dmg.hkecom.order;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private User admin() {
        return userRepository.save(User.builder().email("order-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
    }

    private Order persistOrder(Long customerId, OrderStatus status) {
        Order order = orderRepository.save(Order.builder().customerId(customerId).status(status)
                .idempotencyKey("key-" + System.nanoTime()).shippingAddress("123 Main St")
                .subtotal(BigDecimal.TEN).totalDiscount(BigDecimal.ZERO).couponDiscount(BigDecimal.ZERO)
                .totalTax(BigDecimal.ZERO).grandTotal(BigDecimal.TEN).build());
        orderStatusHistoryRepository.save(OrderStatusHistory.builder().orderId(order.getId())
                .previousStatus(null).newStatus(status).actorEmail("system").build());
        return order;
    }

    @Test
    void customerListsOnlyOwnOrders() throws Exception {
        User owner = customer("owner1@example.com");
        User other = customer("other1@example.com");
        persistOrder(owner.getId(), OrderStatus.PLACED);
        persistOrder(other.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void customerListFiltersyByStatus() throws Exception {
        User owner = customer("owner2@example.com");
        persistOrder(owner.getId(), OrderStatus.PLACED);
        persistOrder(owner.getId(), OrderStatus.CANCELLED);

        mockMvc.perform(get("/api/v1/orders").param("status", "CANCELLED")
                        .header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].status").value("CANCELLED"));
    }

    @Test
    void adminCannotUseCustomerListEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/orders").header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminListsAllOrders() throws Exception {
        User customerA = customer("a3@example.com");
        User customerB = customer("b3@example.com");
        persistOrder(customerA.getId(), OrderStatus.PLACED);
        persistOrder(customerB.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/admin").header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void customerCannotUseAdminListEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/orders/admin").header("Authorization", "Bearer " + tokenFor(customer("c4@example.com"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerCanViewOwnOrderDetail() throws Exception {
        User owner = customer("owner5@example.com");
        Order order = persistOrder(owner.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/" + order.getId()).header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(order.getId()));
    }

    @Test
    void otherCustomerCannotViewSomeoneElsesOrder() throws Exception {
        User owner = customer("owner6@example.com");
        User intruder = customer("intruder6@example.com");
        Order order = persistOrder(owner.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/" + order.getId()).header("Authorization", "Bearer " + tokenFor(intruder)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanViewAnyOrderDetail() throws Exception {
        User owner = customer("owner7@example.com");
        Order order = persistOrder(owner.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/" + order.getId()).header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isOk());
    }

    @Test
    void gettingUnknownOrderIsForbiddenForCustomer() throws Exception {
        mockMvc.perform(get("/api/v1/orders/999999").header("Authorization", "Bearer " + tokenFor(customer("c8@example.com"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void gettingUnknownOrderReturns404ForAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/orders/999999").header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerCanViewOrderHistory() throws Exception {
        User owner = customer("owner9@example.com");
        Order order = persistOrder(owner.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/history").header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].newStatus").value("PLACED"));
    }

    @Test
    void otherCustomerCannotViewSomeoneElsesOrderHistory() throws Exception {
        User owner = customer("owner10@example.com");
        User intruder = customer("intruder10@example.com");
        Order order = persistOrder(owner.getId(), OrderStatus.PLACED);

        mockMvc.perform(get("/api/v1/orders/" + order.getId() + "/history").header("Authorization", "Bearer " + tokenFor(intruder)))
                .andExpect(status().isForbidden());
    }
}
