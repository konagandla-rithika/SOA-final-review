package com.hospitality.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hospitality.auth.security.JwtTokenProvider;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtTokenProviderTest {

    private static final String SECRET = "unit-test-secret-key-0123456789-abcdefghij";

    @Test
    void roundTripKeepsSubjectRoleAndUserId() {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, 3600, "issuer-a");
        var claims = provider.parse(provider.generateToken(7L, "eve", "STAFF"));
        assertThat(claims.getSubject()).isEqualTo("eve");
        assertThat(claims.get("role", String.class)).isEqualTo("STAFF");
        assertThat(claims.get("uid", Number.class).longValue()).isEqualTo(7L);
    }

    @Test
    void expiredTokenIsRejected() {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, -10, "issuer-a");
        String token = provider.generateToken(1L, "eve", "GUEST");
        assertThatThrownBy(() -> provider.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tokenFromAnotherIssuerOrKeyIsRejected() {
        JwtTokenProvider a = new JwtTokenProvider(SECRET, 3600, "issuer-a");
        JwtTokenProvider b = new JwtTokenProvider(SECRET, 3600, "issuer-b");
        JwtTokenProvider c = new JwtTokenProvider("a-completely-different-secret-0123456789-xyz", 3600, "issuer-a");
        assertThatThrownBy(() -> a.parse(b.generateToken(1L, "x", "GUEST"))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> a.parse(c.generateToken(1L, "x", "GUEST"))).isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtTokenProvider provider = new JwtTokenProvider(SECRET, 3600, "issuer-a");
        String token = provider.generateToken(1L, "x", "GUEST");
        String tampered = token.substring(0, token.length() - 3) + "abc";
        assertThatThrownBy(() -> provider.parse(tampered)).isInstanceOf(JwtException.class);
    }
}
