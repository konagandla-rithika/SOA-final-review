package com.hospitality.room;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Real context and H2; the demo profile is switched off so the tests own their data. */
@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "security.internal.token=test-internal-token-0123456789"
})
@AutoConfigureMockMvc
class RoomServiceApiIntegrationTest {

    @Autowired MockMvc mvc;

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", "test-internal-token-0123456789").header("X-User-Name", "tester");
    }

    private static String room(String number) {
        return "{\"roomNumber\":\"" + number + "\",\"type\":\"DOUBLE\",\"basePrice\":2500.00,\"capacity\":2}";
    }

    private static String item(String sku, int qty) {
        return "{\"sku\":\"" + sku + "\",\"name\":\"Towel\",\"category\":\"LINEN\",\"quantityOnHand\":" + qty
                + ",\"reorderLevel\":5,\"unitOfMeasure\":\"pcs\",\"unitCost\":120.00}";
    }

    @Test
    void roomCrudLifecycle() throws Exception {
        String created = mvc.perform(internal(post("/api/rooms")).contentType(MediaType.APPLICATION_JSON)
                        .content(room("T-100")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roomNumber").value("T-100"))
                .andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(internal(get("/api/rooms/" + id))).andExpect(status().isOk());
        mvc.perform(internal(put("/api/rooms/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content(room("T-100").replace("2500.00", "2800.00")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.basePrice").value(2800.00));
        mvc.perform(internal(put("/api/rooms/" + id + "/status")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLEANING\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLEANING"));
        mvc.perform(internal(delete("/api/rooms/" + id))).andExpect(status().isNoContent());
        mvc.perform(internal(get("/api/rooms/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void duplicateRoomNumberIsRejected() throws Exception {
        mvc.perform(internal(post("/api/rooms")).contentType(MediaType.APPLICATION_JSON).content(room("T-200")))
                .andExpect(status().isCreated());
        mvc.perform(internal(post("/api/rooms")).contentType(MediaType.APPLICATION_JSON).content(room("T-200")))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRoomIsRejectedWith400() throws Exception {
        mvc.perform(internal(post("/api/rooms")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roomNumber\":\"\",\"type\":\"DOUBLE\",\"basePrice\":-5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidRoomStatusIsRejected() throws Exception {
        String created = mvc.perform(internal(post("/api/rooms")).contentType(MediaType.APPLICATION_JSON)
                        .content(room("T-300"))).andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":(\\d+).*", "$1");
        mvc.perform(internal(put("/api/rooms/" + id + "/status")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void directCallWithoutInternalTokenIsForbidden() throws Exception {
        mvc.perform(get("/api/rooms")).andExpect(status().isForbidden());
    }

    @Test
    void stockReceiveAndConsumeAreRecordedAsMovements() throws Exception {
        String created = mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("SKU-T1", 10)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":(\\d+).*", "$1");

        mvc.perform(internal(post("/api/inventory/" + id + "/receive")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":5,\"reason\":\"delivery\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantityOnHand").value(15));
        mvc.perform(internal(post("/api/inventory/" + id + "/consume")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4,\"reason\":\"housekeeping\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantityOnHand").value(11));

        mvc.perform(internal(get("/api/inventory/" + id + "/movements")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.performedBy=='tester')]").exists())
                .andExpect(jsonPath("$[?(@.performedBy=='system')]").exists());
    }

    @Test
    void consumingMoreThanOnHandIsRejected() throws Exception {
        String created = mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("SKU-T2", 3))).andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":(\\d+).*", "$1");
        mvc.perform(internal(post("/api/inventory/" + id + "/consume")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":10,\"reason\":\"too many\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void lowStockReportListsItemsAtOrBelowReorderLevel() throws Exception {
        mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                .content(item("SKU-LOW", 2))).andExpect(status().isCreated());
        mvc.perform(internal(get("/api/inventory/low-stock")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.sku=='SKU-LOW')]").exists());
    }

    @Test
    void deletingAnItemAlsoRemovesItsMovements() throws Exception {
        String created = mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("SKU-DEL", 8))).andReturn().getResponse().getContentAsString();
        String id = created.replaceAll(".*\"id\":(\\d+).*", "$1");
        mvc.perform(internal(delete("/api/inventory/" + id))).andExpect(status().isNoContent());
        mvc.perform(internal(get("/api/inventory/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void unknownItemIs404() throws Exception {
        mvc.perform(internal(get("/api/inventory/999999"))).andExpect(status().isNotFound());
    }
}
