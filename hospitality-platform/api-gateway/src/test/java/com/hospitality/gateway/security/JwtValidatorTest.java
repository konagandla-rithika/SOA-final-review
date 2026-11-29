package com.hospitality.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class JwtValidatorTest {

    private static final String SECRET = "unit-test-secret-key-0123456789-abcdefghij";
    private static final String ISSUER = "hospitality-auth-service";

    private final JwtValidator validator = new JwtValidator(SECRET, ISSUER);

    private String token(String secret, String issuer, long ttlMillis) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject("guest1").issuer(issuer).claim("role", "GUEST")
                .expiration(new Date(System.currentTimeMillis() + ttlMillis))
                .signWith(key).compact();
    }

    @Test
    void acceptsValidToken() {
        assertThat(validator.validate(token(SECRET, ISSUER, 60_000)).getSubject()).isEqualTo("guest1");
    }

    @Test
    void rejectsWrongSignature() {
        String forged = token("another-secret-key-0123456789-abcdefghijkl", ISSUER, 60_000);
        assertThatThrownBy(() -> validator.validate(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsWrongIssuer() {
        assertThatThrownBy(() -> validator.validate(token(SECRET, "someone-else", 60_000))).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredToken() {
        assertThatThrownBy(() -> validator.validate(token(SECRET, ISSUER, -1_000))).isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new JwtValidator("short", ISSUER)).isInstanceOf(IllegalStateException.class);
    }
}
