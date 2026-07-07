package com.dmg.hkecom.auth;

import com.dmg.hkecom.auth.dto.AuthResponse;
import com.dmg.hkecom.auth.dto.LoginRequest;
import com.dmg.hkecom.auth.dto.RegisterRequest;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private AuthenticationManager authenticationManager;

    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        authService = new AuthServiceImpl(userRepository, passwordEncoder, jwtService, authenticationManager);
    }

    @Test
    void registerCreatesCustomerAndReturnsToken() {
        RegisterRequest request = new RegisterRequest("new@example.com", "password123", "New User");
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        when(jwtService.generateToken("new@example.com", "CUSTOMER")).thenReturn("token-123");
        Instant expiry = Instant.now().plusSeconds(3600);
        when(jwtService.extractExpiration("token-123")).thenReturn(expiry);

        AuthResponse response = authService.register(request);

        assertThat(response.token()).isEqualTo("token-123");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.email()).isEqualTo("new@example.com");
        assertThat(response.role()).isEqualTo(Role.CUSTOMER);
        assertThat(response.expiresAt()).isEqualTo(expiry);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(captor.getValue().getRole()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void registerRejectsDuplicateEmailUpfront() {
        RegisterRequest request = new RegisterRequest("dup@example.com", "password123", "Dup User");
        when(userRepository.existsByEmail("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(ConflictException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void registerTranslatesConcurrentDuplicateSaveIntoConflict() {
        RegisterRequest request = new RegisterRequest("race@example.com", "password123", "Race User");
        when(userRepository.existsByEmail("race@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        when(userRepository.save(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void loginAuthenticatesAndReturnsTokenForPrincipal() {
        LoginRequest request = new LoginRequest("existing@example.com", "password123");
        User principal = User.builder()
                .id(5L)
                .email("existing@example.com")
                .passwordHash("hashed")
                .fullName("Existing User")
                .role(Role.ADMIN)
                .build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        when(authenticationManager.authenticate(any())).thenReturn(authentication);
        when(jwtService.generateToken("existing@example.com", "ADMIN")).thenReturn("token-456");
        Instant expiry = Instant.now().plusSeconds(3600);
        when(jwtService.extractExpiration("token-456")).thenReturn(expiry);

        AuthResponse response = authService.login(request);

        assertThat(response.token()).isEqualTo("token-456");
        assertThat(response.email()).isEqualTo("existing@example.com");
        assertThat(response.role()).isEqualTo(Role.ADMIN);
    }
}
