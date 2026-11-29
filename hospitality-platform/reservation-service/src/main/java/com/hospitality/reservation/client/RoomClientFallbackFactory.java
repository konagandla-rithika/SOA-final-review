package com.hospitality.reservation.client;

import com.hospitality.reservation.dto.RoomDto;
import feign.FeignException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Used when the room-service call fails or its circuit is open. Room data is
 * needed to make a safe booking, so reads fail fast with a clear status instead of
 * guessing. Occupancy is advisory (it only tunes the price), so it degrades to a
 * neutral value.
 */
@Component
public class RoomClientFallbackFactory implements FallbackFactory<RoomClient> {

    private static final Logger log = LoggerFactory.getLogger(RoomClientFallbackFactory.class);

    @Override
    public RoomClient create(Throwable cause) {
        return new RoomClient() {
            @Override
            public RoomDto getRoom(Long id) {
                if (cause instanceof FeignException fe && fe.status() == 404) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room " + id + " not found");
                }
                throw unavailable("getRoom", cause);
            }

            @Override
            public List<RoomDto> getBookableRooms(String type) {
                throw unavailable("getBookableRooms", cause);
            }

            @Override
            public RoomDto updateStatus(Long id, Map<String, String> body) {
                throw unavailable("updateStatus", cause);
            }

            @Override
            public Map<String, Object> consumeStay(Map<String, Object> body) {
                // Stock deduction is bookkeeping, not a precondition of check-out: report it as deferred.
                log.warn("room-service stock deduction unavailable for stay {}: {}",
                        body.get("reservationCode"), cause.toString());
                return Map.of("status", "DEFERRED");
            }

            @Override
            public Map<String, Object> getOccupancy() {
                log.warn("room-service occupancy unavailable, using neutral 0.5: {}", cause.toString());
                return Map.of("occupancyRate", 0.5d);
            }
        };
    }

    private ResponseStatusException unavailable(String operation, Throwable cause) {
        log.warn("room-service {} failed: {}", operation, cause.toString());
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "room-service is unavailable, please retry");
    }
}
