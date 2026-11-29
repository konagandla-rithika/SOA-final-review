package com.hospitality.room.service;

import com.hospitality.room.config.StayConsumptionProperties;
import com.hospitality.room.dto.ReplenishmentSuggestion;
import com.hospitality.room.entity.InventoryItem;
import com.hospitality.room.entity.StockMovement;
import com.hospitality.room.repository.InventoryItemRepository;
import com.hospitality.room.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Looks at recent real consumption (including the automatic check-out deductions) to say how
 * many days each item will last and how much to order, instead of only reacting once the fixed
 * reorder level has already been crossed.
 */
@Service
public class ReplenishmentService {

    static final String CRITICAL = "CRITICAL";
    static final String WARNING = "WARNING";
    static final String OK = "OK";

    private static final Map<String, Integer> RANK = Map.of(CRITICAL, 0, WARNING, 1, OK, 2);

    private final InventoryItemRepository itemRepository;
    private final StockMovementRepository movementRepository;
    private final StayConsumptionProperties properties;

    public ReplenishmentService(InventoryItemRepository itemRepository,
                                StockMovementRepository movementRepository,
                                StayConsumptionProperties properties) {
        this.itemRepository = itemRepository;
        this.movementRepository = movementRepository;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<ReplenishmentSuggestion> suggestions(boolean onlyActionable) {
        Instant since = Instant.now().minus(properties.getUsageWindowDays(), ChronoUnit.DAYS);
        return itemRepository.findAll().stream()
                .map(item -> evaluate(item, since))
                .filter(s -> !onlyActionable || !OK.equals(s.urgency()))
                .sorted(Comparator
                        .comparing((ReplenishmentSuggestion s) -> RANK.get(s.urgency()))
                        .thenComparing(ReplenishmentSuggestion::sku))
                .toList();
    }

    private ReplenishmentSuggestion evaluate(InventoryItem item, Instant since) {
        Long signedSum = movementRepository.sumQuantitySince(
                item.getId(), StockMovement.MovementType.CONSUMPTION, since);
        long used = signedSum == null ? 0L : Math.abs(signedSum);
        double avgDaily = (double) used / Math.max(1, properties.getUsageWindowDays());

        Double daysOfCover = null;
        if (avgDaily > 0) {
            daysOfCover = BigDecimal.valueOf(item.getQuantityOnHand() / avgDaily)
                    .setScale(1, RoundingMode.HALF_UP).doubleValue();
        }

        String urgency = OK;
        if (item.getQuantityOnHand() <= item.getReorderLevel()) {
            urgency = CRITICAL;
        } else if (daysOfCover != null && daysOfCover < properties.getWarningCoverDays()) {
            urgency = WARNING;
        }

        int orderQuantity = 0;
        if (!OK.equals(urgency)) {
            int floorTarget = item.getReorderLevel() * properties.getMinTargetMultiplier();
            int coverTarget = (int) Math.ceil(avgDaily * properties.getTargetCoverDays())
                    + item.getReorderLevel();
            orderQuantity = Math.max(0, Math.max(floorTarget, coverTarget) - item.getQuantityOnHand());
        }

        BigDecimal cost = item.getUnitCost()
                .multiply(BigDecimal.valueOf(orderQuantity))
                .setScale(2, RoundingMode.HALF_UP);

        return new ReplenishmentSuggestion(item.getId(), item.getSku(), item.getName(),
                item.getCategory(), item.getQuantityOnHand(), item.getReorderLevel(),
                BigDecimal.valueOf(avgDaily).setScale(2, RoundingMode.HALF_UP).doubleValue(),
                daysOfCover, urgency, orderQuantity, cost);
    }
}
