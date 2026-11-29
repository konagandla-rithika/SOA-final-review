package com.hospitality.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

/** Drives the real filter with mock exchanges: no network, no Eureka. */
class JwtAuthenticationFilterTest {

    private static final String SECRET = "unit-test-secret-key-0123456789-abcdefghij";
    private static final String ISSUER = "hospitality-auth-service";

    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
            new JwtValidator(SECRET, ISSUER), new RouteAuthorization());

    private String token(String role, long ttlMillis) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject("user1").issuer(ISSUER).claim("uid", 5).claim("role", role)
                .expiration(new Date(System.currentTimeMillis() + ttlMillis)).signWith(key).compact();
    }

    private MockServerWebExchange exchange(HttpMethod method, String path, String bearer) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.method(method, path);
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return MockServerWebExchange.from(builder.build());
    }

    private HttpStatus run(MockServerWebExchange exchange, AtomicReference<ServerHttpRequest> forwarded) {
        filter.filter(exchange, ex -> {
            forwarded.set(ex.getRequest());
            return Mono.empty();
        }).block();
        return exchange.getResponse().getStatusCode() == null
                ? HttpStatus.OK : HttpStatus.valueOf(exchange.getResponse().getStatusCode().value());
    }

    @Test
    void missingTokenIs401AndNothingIsForwarded() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.GET, "/api/rooms", null), forwarded)).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void expiredTokenIs401() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.GET, "/api/rooms", token("ADMIN", -5_000)), forwarded))
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void garbageTokenIs401() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.GET, "/api/rooms", "not.a.jwt"), forwarded))
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void guestOnAdminRouteIs403() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.POST, "/api/rooms", token("GUEST", 60_000)), forwarded))
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void validTokenIsForwardedWithVerifiedIdentityHeaders() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.GET, "/api/reservations", token("GUEST", 60_000)), forwarded))
                .isEqualTo(HttpStatus.OK);
        assertThat(forwarded.get().getHeaders().getFirst("X-User-Name")).isEqualTo("user1");
        assertThat(forwarded.get().getHeaders().getFirst("X-User-Role")).isEqualTo("GUEST");
        assertThat(forwarded.get().getHeaders().getFirst("X-User-Id")).isEqualTo("5");
    }

    @Test
    void spoofedRoleHeaderIsReplacedByTheTokenRole() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/reservations")
                        .header("Authorization", "Bearer " + token("GUEST", 60_000))
                        .header("X-User-Role", "ADMIN").build());
        run(exchange, forwarded);
        assertThat(forwarded.get().getHeaders().get("X-User-Role")).containsExactly("GUEST");
    }

    @Test
    void loginIsPublic() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.POST, "/api/auth/login", null), forwarded)).isEqualTo(HttpStatus.OK);
        assertThat(forwarded.get()).isNotNull();
    }

    @Test
    void corsPreflightPassesWithoutToken() {
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        assertThat(run(exchange(HttpMethod.OPTIONS, "/api/rooms", null), forwarded)).isEqualTo(HttpStatus.OK);
    }
}
