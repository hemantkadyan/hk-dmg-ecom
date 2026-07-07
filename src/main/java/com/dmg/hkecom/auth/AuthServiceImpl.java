package com.dmg.hkecom.auth;

import com.dmg.hkecom.auth.dto.AuthResponse;
import com.dmg.hkecom.auth.dto.LoginRequest;
import com.dmg.hkecom.auth.dto.RegisterRequest;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.security.JwtService;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    @Override
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException("An account with email %s already exists".formatted(request.email()));
        }
        User user = User.builder()
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .role(Role.CUSTOMER)
                .build();
        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException ex) {
            // Two concurrent registrations for the same email can both pass the
            // existsByEmail check above; the DB's unique constraint is the real guard,
            // this just translates its rejection into the same 409 shape.
            throw new ConflictException("An account with email %s already exists".formatted(request.email()));
        }
        return issueToken(user);
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        User user = (User) authentication.getPrincipal();
        return issueToken(user);
    }

    private AuthResponse issueToken(User user) {
        String token = jwtService.generateToken(user.getEmail(), user.getRole().name());
        Instant expiresAt = jwtService.extractExpiration(token);
        return new AuthResponse(token, "Bearer", expiresAt, user.getEmail(), user.getRole());
    }
}
