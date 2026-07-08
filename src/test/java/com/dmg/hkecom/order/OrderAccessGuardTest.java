package com.dmg.hkecom.order;

import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderAccessGuardTest {

    @Mock
    private OrderRepository orderRepository;

    private OrderAccessGuard guard;

    private OrderAccessGuard guard() {
        return new OrderAccessGuard(orderRepository);
    }

    @Test
    void allowsTheOwningCustomer() {
        guard = guard();
        User customer = User.builder().id(1L).email("a@example.com").passwordHash("h").fullName("A").role(Role.CUSTOMER).build();
        Order order = Order.builder().id(10L).customerId(1L).build();
        when(orderRepository.findById(10L)).thenReturn(Optional.of(order));
        Authentication authentication = new UsernamePasswordAuthenticationToken(customer, null, customer.getAuthorities());

        assertThat(guard.isOwner(authentication, 10L)).isTrue();
    }

    @Test
    void deniesADifferentCustomer() {
        guard = guard();
        User customer = User.builder().id(2L).email("b@example.com").passwordHash("h").fullName("B").role(Role.CUSTOMER).build();
        Order order = Order.builder().id(10L).customerId(1L).build();
        when(orderRepository.findById(10L)).thenReturn(Optional.of(order));
        Authentication authentication = new UsernamePasswordAuthenticationToken(customer, null, customer.getAuthorities());

        assertThat(guard.isOwner(authentication, 10L)).isFalse();
    }

    @Test
    void deniesWhenOrderDoesNotExist() {
        guard = guard();
        User customer = User.builder().id(1L).email("a@example.com").passwordHash("h").fullName("A").role(Role.CUSTOMER).build();
        when(orderRepository.findById(99L)).thenReturn(Optional.empty());
        Authentication authentication = new UsernamePasswordAuthenticationToken(customer, null, customer.getAuthorities());

        assertThat(guard.isOwner(authentication, 99L)).isFalse();
    }

    @Test
    void deniesWhenPrincipalIsNotAUser() {
        guard = guard();
        Authentication authentication = new TestingAuthenticationToken("not-a-user", null);

        assertThat(guard.isOwner(authentication, 10L)).isFalse();
    }
}
