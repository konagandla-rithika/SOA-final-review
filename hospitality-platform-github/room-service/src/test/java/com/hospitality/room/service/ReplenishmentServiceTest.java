package com.hospitality.room.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.hospitality.room.config.StayConsumptionProperties;
import com.hospitality.room.dto.ReplenishmentSuggestion;
import com.hospitality.room.entity.InventoryItem;
import com.hospitality.room.entity.StockMovement;
import com.hospitality.room.repository.InventoryItemRepository;
import com.hospitality.room.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReplenishmentServiceTest {

    private InventoryItemRepository items;
    private StockMovementRepository movements;
    private ReplenishmentService service;

    @BeforeEach
    void setUp() {
        items = mock(InventoryItemRepository.class);
        movements = mock(StockMovementRepository.class);
        service = new ReplenishmentService(items, movements, new StayConsumptionProperties());
    }

    private static InventoryItem item(long id, String sku, int onHand, int reorder, String cost) {
        InventoryItem item = new InventoryItem();
        item.setId(id);
        item.setSku(sku);
        item.setName(sku);
        item.setCategory("TEST");
        item.setQuantityOnHand(onHand);
        item.setReorderLevel(reorder);
        item.setUnitCost(new BigDecimal(cost));
        return item;
    }

    @Test
    void itemBurningFastIsWarnedBeforeReachingReorderLevel() {
        // 70 units used over the 7-day window = 10/day; 50 on hand = 5 days of cover.
        when(items.findAll()).thenReturn(List.of(item(1, "FAST", 50, 20, "2.00")));
        when(movements.sumQuantitySince(eq(1L), eq(StockMovement.MovementType.CONSUMPTION), any()))
                .thenReturn(-70L);

        ReplenishmentSuggestion s = service.suggestions(false).get(0);

        assertThat(s.avgDailyUsage()).isEqualTo(10.0);
        assertThat(s.daysOfCover()).isEqualTo(5.0);
        assertThat(s.urgency()).isEqualTo("WARNING");
        // order up to max(20*3, 10*14+20) = 160, minus 50 on hand
        assertThat(s.suggestedOrderQuantity()).isEqualTo(110);
        assertThat(s.estimatedCost()).isEqualByComparingTo("220.00");
    }

    @Test
    void itemAtOrBelowReorderLevelIsCriticalEvenWithNoUsage() {
        when(items.findAll()).thenReturn(List.of(item(2, "LOW", 4, 10, "5.00")));
        when(movements.sumQuantitySince(eq(2L), any(), any())).thenReturn(null);

        ReplenishmentSuggestion s = service.suggestions(false).get(0);

        assertThat(s.urgency()).isEqualTo("CRITICAL");
        assertThat(s.daysOfCover()).isNull();
        assertThat(s.suggestedOrderQuantity()).isEqualTo(26); // 10*3 - 4
    }

    @Test
    void healthyItemsAreHiddenWhenOnlyActionableAndSortedLastOtherwise() {
        when(items.findAll()).thenReturn(List.of(
                item(3, "OKAY", 500, 10, "1.00"),
                item(4, "CRIT", 1, 10, "1.00")));
        when(movements.sumQuantitySince(any(), any(), any())).thenReturn(null);

        assertThat(service.suggestions(true)).extracting(ReplenishmentSuggestion::sku)
                .containsExactly("CRIT");
        assertThat(service.suggestions(false)).extracting(ReplenishmentSuggestion::sku)
                .containsExactly("CRIT", "OKAY");
        assertThat(service.suggestions(false).get(1).suggestedOrderQuantity()).isZero();
    }
}
