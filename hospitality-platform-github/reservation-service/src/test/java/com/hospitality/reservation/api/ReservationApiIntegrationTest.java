package com.hospitality.reservation.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hospitality.reservation.client.PricingClient;
import com.hospitality.reservation.client.RoomClient;
import com.hospitality.reservation.dto.QuoteResponse;
import com.hospitality.reservation.dto.RoomDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Full Spring context (real controllers, filter, service, JPA and H2); only the two
 * outbound Feign clients are replaced, so no other service needs to be running.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "security.internal.token=test-internal-token-0123456789"
})
@AutoConfigureMockMvc
class ReservationApiIntegrationTest {

    private static final String TOKEN = "test-internal-token-0123456789";

    @Autowired MockMvc mvc;
    @MockBean RoomClient roomClient;
    @MockBean PricingClient pricingClient;

    @BeforeEach
    void stubRooms() {
        when(roomClient.getRoom(anyLong())).thenAnswer(inv -> room((Long) inv.getArgument(0), "AVAILABLE"));
        when(roomClient.getOccupancy()).thenReturn(Map.of("occupancyRate", 0.5d));
    }

    private static RoomDto room(Long id, String status) {
        RoomDto room = new RoomDto();
        room.setId(id);
        room.setRoomNumber("R" + id);
        room.setType("DOUBLE");
        room.setStatus(status);
        room.setBasePrice(new BigDecimal("3000.00"));
        room.setCapacity(2);
        return room;
    }

    private static String body(long roomId, LocalDate in, LocalDate out, int guests) {
        return "{\"roomId\":" + roomId + ",\"checkIn\":\"" + in + "\",\"checkOut\":\"" + out
                + "\",\"guests\":" + guests + "}";
    }

    private MockHttpServletRequestBuilder asGuest(MockHttpServletRequestBuilder b, String user) {
        return b.header("X-Internal-Token", TOKEN).header("X-User-Name", user).header("X-User-Role", "GUEST");
    }

    private MockHttpServletRequestBuilder asStaff(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", TOKEN).header("X-User-Name", "frontdesk").header("X-User-Role", "STAFF");
    }

    // ---------- positive ----------

    @Test
    void bookingUsesTheQuoteFromPricingService() throws Exception {
        QuoteResponse quote = new QuoteResponse();
        quote.setTotal(new BigDecimal("10080.00"));
        when(pricingClient.quote(any())).thenReturn(quote);
        LocalDate in = LocalDate.now().plusDays(100);

        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(11, in, in.plusDays(3), 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.guestUsername").value("alice"))
                .andExpect(jsonPath("$.totalAmount").value(10080.00));
    }

    @Test
    void bookingFallsBackToBaseRateWhenPricingReturnsNothing() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(110);

        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(12, in, in.plusDays(2), 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(6000.00));
    }

    @Test
    void bookingStillWorksWhenPricingThrows() throws Exception {
        when(pricingClient.quote(any())).thenThrow(new RuntimeException("connection refused"));
        LocalDate in = LocalDate.now().plusDays(120);

        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(13, in, in.plusDays(1), 1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(3000.00));
    }

    @Test
    void sameDayCheckOutAndCheckInDoNotClash() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(130);

        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(14, in, in.plusDays(2), 2))).andExpect(status().isCreated());
        mvc.perform(asGuest(post("/api/reservations"), "bob").contentType(MediaType.APPLICATION_JSON)
                        .content(body(14, in.plusDays(2), in.plusDays(4), 2))).andExpect(status().isCreated());
    }

    @Test
    void availabilityExcludesBookedRooms() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        when(roomClient.getBookableRooms(any())).thenReturn(List.of(room(15L, "AVAILABLE"), room(16L, "AVAILABLE")));
        LocalDate in = LocalDate.now().plusDays(140);
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(15, in, in.plusDays(2), 2))).andExpect(status().isCreated());

        mvc.perform(asGuest(get("/api/reservations/availability"), "alice")
                        .param("checkIn", in.toString()).param("checkOut", in.plusDays(2).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(16));
    }

    // ---------- negative ----------

    @Test
    void overlappingBookingIsRejectedWith409() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(150);
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(21, in, in.plusDays(4), 2))).andExpect(status().isCreated());

        mvc.perform(asGuest(post("/api/reservations"), "bob").contentType(MediaType.APPLICATION_JSON)
                        .content(body(21, in.plusDays(2), in.plusDays(6), 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void requestWithoutInternalTokenIsForbidden() throws Exception {
        mvc.perform(get("/api/reservations").header("X-User-Name", "alice").header("X-User-Role", "ADMIN"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidBodyIsRejectedWith400() throws Exception {
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkIn\":\"2030-01-01\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tooManyGuestsIsRejectedWith400() throws Exception {
        LocalDate in = LocalDate.now().plusDays(160);
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(22, in, in.plusDays(1), 9)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void roomInMaintenanceCannotBeBooked() throws Exception {
        when(roomClient.getRoom(23L)).thenReturn(room(23L, "MAINTENANCE"));
        LocalDate in = LocalDate.now().plusDays(170);
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(23, in, in.plusDays(1), 2)))
                .andExpect(status().isConflict());
    }

    @Test
    void bookingIsRefusedWith503WhenRoomServiceIsDown() throws Exception {
        when(roomClient.getRoom(24L)).thenThrow(new RuntimeException("connection refused"));
        LocalDate in = LocalDate.now().plusDays(180);
        mvc.perform(asGuest(post("/api/reservations"), "alice").contentType(MediaType.APPLICATION_JSON)
                        .content(body(24, in, in.plusDays(1), 2)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void guestCannotCheckIn() throws Exception {
        mvc.perform(asGuest(post("/api/reservations/1/check-in"), "alice"))
                .andExpect(status().isForbidden());
    }

    @Test
    void guestCannotSeeAnotherGuestsReservation() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(190);
        String response = mvc.perform(asGuest(post("/api/reservations"), "alice")
                        .contentType(MediaType.APPLICATION_JSON).content(body(25, in, in.plusDays(1), 2)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = response.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(asGuest(get("/api/reservations/" + id), "mallory")).andExpect(status().isNotFound());
        mvc.perform(asStaff(get("/api/reservations/" + id))).andExpect(status().isOk());
    }

    // ---------- lifecycle ----------

    @Test
    void cancelledBookingReleasesTheDates() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(200);
        String response = mvc.perform(asGuest(post("/api/reservations"), "alice")
                        .contentType(MediaType.APPLICATION_JSON).content(body(26, in, in.plusDays(2), 2)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = response.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(asGuest(post("/api/reservations/" + id + "/cancel"), "alice"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(asGuest(post("/api/reservations"), "bob").contentType(MediaType.APPLICATION_JSON)
                        .content(body(26, in, in.plusDays(2), 2))).andExpect(status().isCreated());
    }

    // ---------- concurrency ----------

    @Test
    void twoSimultaneousBookingsOfTheSameRoomYieldExactlyOneSuccess() throws Exception {
        when(pricingClient.quote(any())).thenReturn(null);
        LocalDate in = LocalDate.now().plusDays(210);
        String payload = body(27, in, in.plusDays(2), 2);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> attempt = () -> mvc.perform(
                            asGuest(post("/api/reservations"), "racer").contentType(MediaType.APPLICATION_JSON)
                                    .content(payload))
                    .andReturn().getResponse().getStatus();
            Future<Integer> a = pool.submit(attempt);
            Future<Integer> b = pool.submit(attempt);
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(201, 409);
        } finally {
            pool.shutdownNow();
        }
    }
}
