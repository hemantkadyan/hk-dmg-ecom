package com.dmg.hkecom.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-key-that-is-long-enough-for-hs256-please";

    private final JwtService jwtService = new JwtService(SECRET, 60);

    @Test
    void generatesTokenCarryingEmailRoleAndExpiration() {
        String token = jwtService.generateToken("customer@example.com", "CUSTOMER");

        assertThat(jwtService.extractEmail(token)).isEqualTo("customer@example.com");
        assertThat(jwtService.extractRole(token)).isEqualTo("CUSTOMER");
        assertThat(jwtService.extractExpiration(token)).isAfter(Instant.now());
    }

    @Test
    void expiredTokenFailsToParse() {
        JwtService expiringImmediately = new JwtService(SECRET, -1);
        String token = expiringImmediately.generateToken("customer@example.com", "CUSTOMER");

        assertThatThrownBy(() -> expiringImmediately.extractEmail(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenSignedWithDifferentSecretFailsVerification() {
        JwtService otherService = new JwtService("a-completely-different-secret-key-of-sufficient-length", 60);
        String token = otherService.generateToken("customer@example.com", "CUSTOMER");

        assertThatThrownBy(() -> jwtService.extractEmail(token))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    void malformedTokenFailsToParse() {
        assertThatThrownBy(() -> jwtService.extractEmail("not-a-valid-jwt"))
                .isInstanceOf(JwtException.class);
    }
}
