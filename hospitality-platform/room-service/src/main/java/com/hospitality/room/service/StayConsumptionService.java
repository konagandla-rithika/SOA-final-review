package com.hospitality.room.service;

import com.hospitality.room.config.StayConsumptionProperties;
import com.hospitality.room.dto.StayConsumptionRequest;
import com.hospitality.room.dto.StayConsumptionResponse;
import com.hospitality.room.entity.InventoryItem;
import com.hospitality.room.repository.InventoryItemRepository;
import com.hospitality.room.repository.StockMovementRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns a completed stay into stock movements: linen, toiletries, minibar water and cleaning
 * supplies are deducted automatically at check-out instead of being keyed in by hand.
 * Safe to retry - a second call for the same reservation changes nothing.
 */
@Service
public class StayConsumptionService {

    private static final Logger log = LoggerFactory.getLogger(StayConsumptionService.class);

    private final InventoryItemRepository itemRepository;
    private final StockMovementRepository movementRepository;
    private final InventoryService inventoryService;
    private final StayConsumptionProperties properties;

    public StayConsumptionService(InventoryItemRepository itemRepository,
                                  StockMovementRepository movementRepository,
                                  InventoryService inventoryService,
                                  StayConsumptionProperties properties) {
        this.itemRepository = itemRepository;
        this.movementRepository = movementRepository;
        this.inventoryService = inventoryService;
        this.properties = properties;
    }

    @Transactional
    public StayConsumptionResponse consumeForStay(StayConsumptionRequest request, String actor) {
        String code = request.getReservationCode();
        String reason = reasonFor(code);

        if (movementRepository.existsByReason(reason)) {
            log.info("Stay {} was already deducted from stock; ignoring repeat call", code);
            return new StayConsumptionResponse(code, true, List.of(), List.of(), List.of());
        }

        List<StayConsumptionResponse.Line> lines = new ArrayList<>();
        List<String> lowStock = new ArrayList<>();
        List<String> unknown = new ArrayList<>();

        for (Map.Entry<String, Integer> need : requirements(request.getGuests(), request.getNights()).entrySet()) {
            Optional<InventoryItem> found = itemRepository.findBySku(need.getKey());
            if (found.isEmpty()) {
                unknown.add(need.getKey());
                continue;
            }
            InventoryItem item = found.get();
            int requested = need.getValue();
            int consumed = inventoryService.consumeAvailable(item, requested, reason, actor);
            lines.add(new StayConsumptionResponse.Line(item.getSku(), item.getName(), requested,
                    consumed, requested - consumed, item.getQuantityOnHand()));
            if (item.isLowStock()) {
                lowStock.add(item.getSku());
            }
        }

        if (!lowStock.isEmpty()) {
            log.warn("Stay {} left these items at or below reorder level: {}", code, lowStock);
        }
        return new StayConsumptionResponse(code, false, lines, lowStock, unknown);
    }

    /** SKU to whole units needed for a stay; partial units round up. Sorted for stable output. */
    Map<String, Integer> requirements(int guests, int nights) {
        Map<String, Double> raw = new TreeMap<>();
        properties.getPerGuestNight().forEach((sku, perUnit) ->
                raw.merge(sku, perUnit * guests * nights, Double::sum));
        properties.getPerStay().forEach((sku, perStay) -> raw.merge(sku, perStay, Double::sum));

        Map<String, Integer> result = new TreeMap<>();
        raw.forEach((sku, quantity) -> {
            int units = (int) Math.ceil(quantity - 1e-9);
            if (units > 0) {
                result.put(sku, units);
            }
        });
        return result;
    }

    static String reasonFor(String reservationCode) {
        return "Stay " + reservationCode + " check-out";
    }
}
