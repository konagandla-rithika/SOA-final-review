package com.hospitality.room.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hospitality.room.config.StayConsumptionProperties;
import com.hospitality.room.dto.StayConsumptionRequest;
import com.hospitality.room.dto.StayConsumptionResponse;
import com.hospitality.room.entity.InventoryItem;
import com.hospitality.room.entity.StockMovement;
import com.hospitality.room.repository.InventoryItemRepository;
import com.hospitality.room.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StayConsumptionServiceTest {

    private InventoryItemRepository items;
    private StockMovementRepository movements;
    private StayConsumptionService service;

    @BeforeEach
    void setUp() {
        items = mock(InventoryItemRepository.class);   // findBySku defaults to Optional.empty()
        movements = mock(StockMovementRepository.class);
        when(items.save(any(InventoryItem.class))).thenAnswer(inv -> inv.getArgument(0));
        InventoryService inventoryService = new InventoryService(items, movements);
        service = new StayConsumptionService(items, movements, inventoryService,
                new StayConsumptionProperties());
    }

    private static InventoryItem item(String sku, int onHand, int reorder) {
        InventoryItem item = new InventoryItem();
        item.setId(1L);
        item.setSku(sku);
        item.setName(sku + " name");
        item.setCategory("TEST");
        item.setQuantityOnHand(onHand);
        item.setReorderLevel(reorder);
        item.setUnitCost(new BigDecimal("10.00"));
        return item;
    }

    private static StayConsumptionRequest stay(String code, int guests, int nights) {
        StayConsumptionRequest request = new StayConsumptionRequest();
        request.setReservationCode(code);
        request.setRoomType("DOUBLE");
        request.setGuests(guests);
        request.setNights(nights);
        return request;
    }

    @Test
    void requirementsScaleWithGuestsAndNightsAndRoundUp() {
        Map<String, Integer> needs = service.requirements(2, 3);

        assertThat(needs.get("LIN-TOWEL")).isEqualTo(6);      // 1 * 2 guests * 3 nights
        assertThat(needs.get("MBR-WATER")).isEqualTo(6);
        assertThat(needs.get("CLN-DISF")).isEqualTo(1);       // 0.2 per stay rounds up to 1
    }

    @Test
    void deductsStockAndRecordsOneMovementPerItem() {
        InventoryItem towels = item("LIN-TOWEL", 20, 5);
        when(items.findBySku("LIN-TOWEL")).thenReturn(Optional.of(towels));

        StayConsumptionResponse response = service.consumeForStay(stay("RSV-A1", 2, 2), "tester");

        assertThat(response.alreadyProcessed()).isFalse();
        assertThat(towels.getQuantityOnHand()).isEqualTo(16);
        assertThat(response.lines()).hasSize(1);
        assertThat(response.lines().get(0).consumed()).isEqualTo(4);
        assertThat(response.lines().get(0).shortfall()).isZero();
        assertThat(response.unknownSkus()).contains("TOI-SOAP", "CLN-DISF");
        verify(movements).save(any(StockMovement.class));
    }

    @Test
    void shortfallIsReportedInsteadOfFailingOrGoingNegative() {
        InventoryItem towels = item("LIN-TOWEL", 3, 5);
        when(items.findBySku("LIN-TOWEL")).thenReturn(Optional.of(towels));

        StayConsumptionResponse response = service.consumeForStay(stay("RSV-A2", 2, 2), "tester");

        assertThat(towels.getQuantityOnHand()).isZero();
        assertThat(response.lines().get(0).consumed()).isEqualTo(3);
        assertThat(response.lines().get(0).shortfall()).isEqualTo(1);
        assertThat(response.lowStockAfter()).containsExactly("LIN-TOWEL");
    }

    @Test
    void repeatCallForTheSameReservationDoesNothing() {
        when(movements.existsByReason("Stay RSV-A3 check-out")).thenReturn(true);

        StayConsumptionResponse response = service.consumeForStay(stay("RSV-A3", 2, 2), "tester");

        assertThat(response.alreadyProcessed()).isTrue();
        assertThat(response.lines()).isEmpty();
        verify(items, never()).save(any(InventoryItem.class));
        verify(movements, never()).save(any(StockMovement.class));
    }
}
