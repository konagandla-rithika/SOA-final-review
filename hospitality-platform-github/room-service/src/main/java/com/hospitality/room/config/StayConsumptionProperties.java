package com.hospitality.room.config;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Rules behind the stay-based stock automation.
 *
 * <p>Consumption profile: how many units of each SKU a stay uses. Quantity for a stay is
 * {@code ceil(perGuestNight * guests * nights + perStay)}, so partial units always round up.
 * Override from configuration with bracket keys, e.g.
 * {@code inventory.automation.per-guest-night[LIN-TOWEL]=2}.
 */
@Component
@ConfigurationProperties(prefix = "inventory.automation")
public class StayConsumptionProperties {

    /** Units used per guest per night (linen, toiletries, minibar water). */
    private Map<String, Double> perGuestNight = defaultPerGuestNight();

    /** Units used once per stay regardless of guests (turn-down cleaning supplies). */
    private Map<String, Double> perStay = defaultPerStay();

    /** How many days of consumption movements feed the usage average. */
    private int usageWindowDays = 7;

    /** Cover (in days) that a suggested order should restore. */
    private int targetCoverDays = 14;

    /** Items with less cover than this are flagged WARNING before they hit the reorder level. */
    private int warningCoverDays = 7;

    /** Minimum order-up-to level, as a multiple of the reorder level. */
    private int minTargetMultiplier = 3;

    private static Map<String, Double> defaultPerGuestNight() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("LIN-TOWEL", 1.0);
        map.put("TOI-SOAP", 1.0);
        map.put("TOI-SHAM", 1.0);
        map.put("MBR-WATER", 1.0);
        return map;
    }

    private static Map<String, Double> defaultPerStay() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("CLN-DISF", 0.2);
        return map;
    }

    public Map<String, Double> getPerGuestNight() { return perGuestNight; }
    public void setPerGuestNight(Map<String, Double> perGuestNight) { this.perGuestNight = perGuestNight; }

    public Map<String, Double> getPerStay() { return perStay; }
    public void setPerStay(Map<String, Double> perStay) { this.perStay = perStay; }

    public int getUsageWindowDays() { return usageWindowDays; }
    public void setUsageWindowDays(int usageWindowDays) { this.usageWindowDays = usageWindowDays; }

    public int getTargetCoverDays() { return targetCoverDays; }
    public void setTargetCoverDays(int targetCoverDays) { this.targetCoverDays = targetCoverDays; }

    public int getWarningCoverDays() { return warningCoverDays; }
    public void setWarningCoverDays(int warningCoverDays) { this.warningCoverDays = warningCoverDays; }

    public int getMinTargetMultiplier() { return minTargetMultiplier; }
    public void setMinTargetMultiplier(int minTargetMultiplier) { this.minTargetMultiplier = minTargetMultiplier; }
}
