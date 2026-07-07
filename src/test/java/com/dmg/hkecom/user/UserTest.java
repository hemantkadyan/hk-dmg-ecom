package com.dmg.hkecom.user;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {

    @Test
    void exposesUserDetailsContractBackedByEntityFields() {
        User user = User.builder()
                .id(1L)
                .email("customer@example.com")
                .passwordHash("hashed-password")
                .fullName("Jane Doe")
                .role(Role.CUSTOMER)
                .build();

        assertThat(user.getUsername()).isEqualTo("customer@example.com");
        assertThat(user.getPassword()).isEqualTo("hashed-password");
        assertThat(user.getAuthorities())
                .extracting(Object::toString)
                .containsExactly("ROLE_CUSTOMER");
        assertThat(user.isAccountNonExpired()).isTrue();
        assertThat(user.isAccountNonLocked()).isTrue();
        assertThat(user.isCredentialsNonExpired()).isTrue();
        assertThat(user.isEnabled()).isTrue();
    }
}
