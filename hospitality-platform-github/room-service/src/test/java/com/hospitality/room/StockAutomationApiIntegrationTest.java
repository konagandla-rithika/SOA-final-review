package com.hospitality.room;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** End-to-end check of the stay-driven stock automation against a real context and H2. */
@SpringBootTest(properties = {
        "spring.profiles.active=test",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "security.internal.token=test-internal-token-0123456789"
})
@AutoConfigureMockMvc
class StockAutomationApiIntegrationTest {

    @Autowired MockMvc mvc;

    private MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder b) {
        return b.header("X-Internal-Token", "test-internal-token-0123456789").header("X-User-Name", "tester");
    }

    private static String item(String sku, int qty, int reorder, String cost) {
        return "{\"sku\":\"" + sku + "\",\"name\":\"" + sku + "\",\"category\":\"TEST\",\"quantityOnHand\":" + qty
                + ",\"reorderLevel\":" + reorder + ",\"unitOfMeasure\":\"PIECE\",\"unitCost\":" + cost + "}";
    }

    private static String stay(String code, int guests, int nights) {
        return "{\"reservationCode\":\"" + code + "\",\"roomType\":\"DOUBLE\",\"guests\":" + guests
                + ",\"nights\":" + nights + "}";
    }

    @Test
    void checkOutDeductsStockOnceAndFlagsLowItems() throws Exception {
        String towel = mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("LIN-TOWEL", 10, 5, "180.00")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String towelId = towel.replaceAll(".*\"id\":(\\d+).*", "$1");
        mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("TOI-SOAP", 3, 2, "12.50")))
                .andExpect(status().isCreated());

        // 2 guests x 2 nights: 4 towels (enough), 4 soap (only 3 on hand).
        mvc.perform(internal(post("/api/inventory/consume-stay")).contentType(MediaType.APPLICATION_JSON)
                        .content(stay("RSV-IT01", 2, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyProcessed").value(false))
                .andExpect(jsonPath("$.lines[?(@.sku=='LIN-TOWEL')].consumed").value(4))
                .andExpect(jsonPath("$.lines[?(@.sku=='TOI-SOAP')].consumed").value(3))
                .andExpect(jsonPath("$.lines[?(@.sku=='TOI-SOAP')].shortfall").value(1))
                .andExpect(jsonPath("$.lowStockAfter[0]").value("TOI-SOAP"));

        mvc.perform(internal(get("/api/inventory/" + towelId)))
                .andExpect(jsonPath("$.quantityOnHand").value(6));

        // Retrying the same reservation must not deduct twice.
        mvc.perform(internal(post("/api/inventory/consume-stay")).contentType(MediaType.APPLICATION_JSON)
                        .content(stay("RSV-IT01", 2, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyProcessed").value(true));
        mvc.perform(internal(get("/api/inventory/" + towelId)))
                .andExpect(jsonPath("$.quantityOnHand").value(6));

        // The deduction is auditable and attributed.
        mvc.perform(internal(get("/api/inventory/" + towelId + "/movements")))
                .andExpect(jsonPath("$[?(@.reason=='Stay RSV-IT01 check-out')]").exists());
    }

    @Test
    void invalidStayIsRejectedWith400() throws Exception {
        mvc.perform(internal(post("/api/inventory/consume-stay")).contentType(MediaType.APPLICATION_JSON)
                        .content(stay("RSV-BAD", 0, 2)))
                .andExpect(status().isBadRequest());
        mvc.perform(internal(post("/api/inventory/consume-stay")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reservationCode\":\"\",\"guests\":1,\"nights\":1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void consumeStayWithoutInternalTokenIsForbidden() throws Exception {
        mvc.perform(post("/api/inventory/consume-stay").contentType(MediaType.APPLICATION_JSON)
                        .content(stay("RSV-X", 1, 1)))
                .andExpect(status().isForbidden());
    }

    @Test
    void replenishmentReportSuggestsAnOrderForCriticalItems() throws Exception {
        mvc.perform(internal(post("/api/inventory")).contentType(MediaType.APPLICATION_JSON)
                        .content(item("SKU-REP", 1, 10, "100.00")))
                .andExpect(status().isCreated());

        mvc.perform(internal(get("/api/inventory/replenishment?onlyActionable=true")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.sku=='SKU-REP')].urgency").value("CRITICAL"))
                .andExpect(jsonPath("$[?(@.sku=='SKU-REP')].suggestedOrderQuantity").value(29));
    }
}
