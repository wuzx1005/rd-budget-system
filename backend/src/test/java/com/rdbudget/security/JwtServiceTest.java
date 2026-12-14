package com.rdbudget.security;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtServiceTest {

    private final JwtService jwtService =
            new JwtService("unit-test-secret-key-0123456789-abcdefghijklmnopqrstuvwxyz", 8);

    @Test
    void generatesAndParsesToken() {
        String token = jwtService.generate(1L, "admin", "ADMIN");
        Claims claims = jwtService.parse(token);

        assertEquals("1", claims.getSubject());
        assertEquals("admin", claims.get("username", String.class));
        assertEquals("ADMIN", claims.get("role", String.class));
        assertEquals(8 * 3600, jwtService.getExpireSeconds());
    }
}
