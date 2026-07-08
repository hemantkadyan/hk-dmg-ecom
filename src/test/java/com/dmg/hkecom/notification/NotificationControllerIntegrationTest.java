package com.dmg.hkecom.notification;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private NotificationRepository notificationRepository;

    private User customer(String email) {
        return userRepository.save(User.builder().email(email)
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
    }

    private User admin() {
        return userRepository.save(User.builder().email("notif-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
    }

    private String tokenFor(User user) {
        return jwtService.generateToken(user.getEmail(), user.getRole().name());
    }

    @Test
    void customerListsOnlyOwnNotifications() throws Exception {
        User owner = customer("owner1@example.com");
        User other = customer("other1@example.com");
        notificationRepository.save(Notification.builder().customerId(owner.getId())
                .type(NotificationType.ORDER_PLACED).message("Owned").build());
        notificationRepository.save(Notification.builder().customerId(other.getId())
                .type(NotificationType.ORDER_PLACED).message("Not owned").build());

        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].message").value("Owned"));
    }

    @Test
    void adminCannotUseCustomerNotificationsEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", "Bearer " + tokenFor(admin())))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerCanMarkOwnNotificationAsRead() throws Exception {
        User owner = customer("owner2@example.com");
        Notification notification = notificationRepository.save(Notification.builder().customerId(owner.getId())
                .type(NotificationType.ORDER_PLACED).message("Hi").build());

        mockMvc.perform(post("/api/v1/notifications/" + notification.getId() + "/read")
                        .header("Authorization", "Bearer " + tokenFor(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
    }

    @Test
    void otherCustomerCannotMarkSomeoneElsesNotificationAsRead() throws Exception {
        User owner = customer("owner3@example.com");
        User intruder = customer("intruder3@example.com");
        Notification notification = notificationRepository.save(Notification.builder().customerId(owner.getId())
                .type(NotificationType.ORDER_PLACED).message("Hi").build());

        mockMvc.perform(post("/api/v1/notifications/" + notification.getId() + "/read")
                        .header("Authorization", "Bearer " + tokenFor(intruder)))
                .andExpect(status().isNotFound());
    }
}
