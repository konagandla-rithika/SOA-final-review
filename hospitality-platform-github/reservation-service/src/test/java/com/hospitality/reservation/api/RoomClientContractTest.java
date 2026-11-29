package com.hospitality.reservation.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospitality.reservation.dto.RoomDto;
import java.io.InputStream;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * Consumer side of the room-service contract. contracts/room-response.json is the
 * payload this service relies on; room-service has a matching provider test that
 * proves its RoomResponse still produces every field listed here.
 */
class RoomClientContractTest {

    @Test
    void roomDtoCanReadTheAgreedRoomPayload() throws Exception {
        ObjectMapper mapper = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        try (InputStream in = getClass().getResourceAsStream("/contracts/room-response.json")) {
            RoomDto room = mapper.readValue(in, RoomDto.class);
            assertThat(room.getId()).isEqualTo(2L);
            assertThat(room.getRoomNumber()).isEqualTo("102");
            assertThat(room.getType()).isEqualTo("DOUBLE");
            assertThat(room.getStatus()).isEqualTo("AVAILABLE");
            assertThat(room.getBasePrice()).isEqualByComparingTo(new BigDecimal("3000.00"));
            assertThat(room.getCapacity()).isEqualTo(2);
        }
    }
}
