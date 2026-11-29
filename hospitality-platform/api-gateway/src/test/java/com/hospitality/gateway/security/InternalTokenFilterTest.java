package com.hospitality.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class InternalTokenFilterTest {

    @Test
    void stampsTheInternalTokenAndOverwritesAClientSuppliedOne() {
        InternalTokenFilter filter = new InternalTokenFilter("gateway-secret");
        AtomicReference<ServerHttpRequest> forwarded = new AtomicReference<>();
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/rooms").header("X-Internal-Token", "forged").build());

        filter.filter(exchange, ex -> {
            forwarded.set(ex.getRequest());
            return Mono.empty();
        }).block();

        assertThat(forwarded.get().getHeaders().get("X-Internal-Token")).containsExactly("gateway-secret");
    }

    @Test
    void runsAfterTheJwtFilter() {
        assertThat(new InternalTokenFilter("x").getOrder()).isGreaterThan(-100);
    }
}
