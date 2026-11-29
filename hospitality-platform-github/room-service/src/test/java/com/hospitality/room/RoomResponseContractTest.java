package com.hospitality.room;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hospitality.room.dto.RoomResponse;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Provider side of the contract with reservation-service: every field named in
 * contracts/room-response.json must still be present in what RoomResponse serialises to.
 * Removing or renaming a field breaks this test before it breaks the booking flow.
 */
class RoomResponseContractTest {

    @Test
    void roomResponseStillProvidesEveryFieldTheConsumerReads() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        JsonNode contract;
        try (InputStream in = getClass().getResourceAsStream("/contracts/room-response.json")) {
            contract = mapper.readTree(in);
        }
        JsonNode actual = mapper.valueToTree(new RoomResponse());

        List<String> missing = new ArrayList<>();
        for (Iterator<String> it = contract.fieldNames(); it.hasNext(); ) {
            String field = it.next();
            if (!actual.has(field)) {
                missing.add(field);
            }
        }
        assertThat(missing).as("fields in the contract but not produced by RoomResponse").isEmpty();
    }
}
