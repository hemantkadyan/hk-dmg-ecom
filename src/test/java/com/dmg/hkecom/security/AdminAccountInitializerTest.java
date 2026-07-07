package com.dmg.hkecom.security;

import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminAccountInitializerTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void skipsCreationWhenAdminAlreadyExists() {
        when(userRepository.existsByEmail("admin@hkecom.local")).thenReturn(true);
        AdminAccountInitializer initializer = new AdminAccountInitializer(
                userRepository, passwordEncoder, "admin@hkecom.local", "ChangeMe123!", "System Administrator");

        initializer.run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createsAdminWhenNoneExists() {
        when(userRepository.existsByEmail("admin@hkecom.local")).thenReturn(false);
        when(passwordEncoder.encode("ChangeMe123!")).thenReturn("hashed");
        AdminAccountInitializer initializer = new AdminAccountInitializer(
                userRepository, passwordEncoder, "admin@hkecom.local", "ChangeMe123!", "System Administrator");

        initializer.run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("admin@hkecom.local");
        assertThat(saved.getPasswordHash()).isEqualTo("hashed");
        assertThat(saved.getFullName()).isEqualTo("System Administrator");
        assertThat(saved.getRole()).isEqualTo(Role.ADMIN);
    }
}
