package com.hospitality.room.dto;

import java.util.List;

/** What a check-out deducted from stock, and which items now need attention. */
public record StayConsumptionResponse(
        String reservationCode,
        boolean alreadyProcessed,
        List<Line> lines,
        List<String> lowStockAfter,
        List<String> unknownSkus) {

    public record Line(String sku, String name, int requested, int consumed,
                       int shortfall, int balanceAfter) { }
}
