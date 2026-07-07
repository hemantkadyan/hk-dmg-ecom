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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CouponControllerIntegrationTest extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private CouponRepository couponRepository;
    @Autowired
    private CouponService couponService;

    private String adminToken() {
        User admin = userRepository.save(User.builder().email("coupon-admin@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Admin").role(Role.ADMIN).build());
        return jwtService.generateToken(admin.getEmail(), admin.getRole().name());
    }

    private String customerToken() {
        User customer = userRepository.save(User.builder().email("coupon-customer@example.com")
                .passwordHash(passwordEncoder.encode("password123")).fullName("Customer").role(Role.CUSTOMER).build());
        return jwtService.generateToken(customer.getEmail(), customer.getRole().name());
    }

    @Test
    void allEndpointsRequireAdminRole() throws Exception {
        mockMvc.perform(get("/api/v1/coupons").header("Authorization", "Bearer " + customerToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCreatesUpdatesAndDeletesCoupon() throws Exception {
        String token = adminToken();

        String createResponse = mockMvc.perform(post("/api/v1/coupons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"welcome10","type":"PERCENTAGE","value":0.10,
                                 "startsAt":"2020-01-01T00:00:00Z","endsAt":"2030-01-01T00:00:00Z",
                                 "minOrderValue":0}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("WELCOME10"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) com.jayway.jsonpath.JsonPath.read(createResponse, "$.id")).longValue();

        mockMvc.perform(get("/api/v1/coupons/" + id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/coupons/" + id)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"welcome20","type":"PERCENTAGE","value":0.20,
                                 "startsAt":"2020-01-01T00:00:00Z","endsAt":"2030-01-01T00:00:00Z",
                                 "minOrderValue":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("WELCOME20"));

        mockMvc.perform(get("/api/v1/coupons").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/coupons/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    @Test
    void createRejectsDuplicateCode() throws Exception {
        String token = adminToken();
        couponRepository.save(Coupon.builder().code("DUPCODE").type(DiscountType.FLAT).value(BigDecimal.TEN)
                .startsAt(Instant.now().minus(1, ChronoUnit.DAYS)).endsAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .minOrderValue(BigDecimal.ZERO).active(true).build());

        mockMvc.perform(post("/api/v1/coupons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"dupcode","type":"FLAT","value":5,
                                 "startsAt":"2020-01-01T00:00:00Z","endsAt":"2030-01-01T00:00:00Z",
                                 "minOrderValue":0}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void getUnknownCouponReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/coupons/999999").header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentRedemptionsNeverExceedGlobalUsageLimit() throws Exception {
        Coupon coupon = couponRepository.save(Coupon.builder().code("LIMITED2").type(DiscountType.PERCENTAGE)
                .value(new BigDecimal("0.10")).startsAt(Instant.now().minus(1, ChronoUnit.DAYS))
                .endsAt(Instant.now().plus(1, ChronoUnit.DAYS)).minOrderValue(BigDecimal.ZERO)
                .globalUsageLimit(2).active(true).build());

        int threadCount = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            long customerId = 1000L + i;
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    couponService.redeem("LIMITED2", customerId, new BigDecimal("100.00"));
                    successCount.incrementAndGet();
                } catch (com.dmg.hkecom.common.exception.BusinessRuleException ex) {
                    failureCount.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        readyLatch.await();
        startLatch.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(2);
        assertThat(failureCount.get()).isEqualTo(4);
    }
}
