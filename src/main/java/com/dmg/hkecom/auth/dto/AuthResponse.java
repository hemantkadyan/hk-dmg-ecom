package com.dmg.hkecom.auth.dto;

import com.dmg.hkecom.user.Role;

import java.time.Instant;

public record AuthResponse(
        String token,
        String tokenType,
        Instant expiresAt,
        String email,
        Role role
) {
}
