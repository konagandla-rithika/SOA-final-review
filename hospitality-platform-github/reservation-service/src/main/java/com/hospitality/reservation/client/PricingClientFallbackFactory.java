package com.hospitality.reservation.client;

import com.hospitality.reservation.dto.QuoteRequest;
import com.hospitality.reservation.dto.QuoteResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/** Returns no quote, which ReservationService turns into a base-rate price. */
@Component
public class PricingClientFallbackFactory implements FallbackFactory<PricingClient> {

    private static final Logger log = LoggerFactory.getLogger(PricingClientFallbackFactory.class);

    @Override
    public PricingClient create(Throwable cause) {
        return new PricingClient() {
            @Override
            public QuoteResponse quote(QuoteRequest request) {
                log.warn("pricing-service unavailable, no quote returned: {}", cause.toString());
                return null;
            }
        };
    }
}
