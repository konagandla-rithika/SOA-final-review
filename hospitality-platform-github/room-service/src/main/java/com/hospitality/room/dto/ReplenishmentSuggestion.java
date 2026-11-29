package com.hospitality.room.dto;

import java.math.BigDecimal;

/** One row of the replenishment report: how long stock will last and what to order. */
public record ReplenishmentSuggestion(
        Long itemId,
        String sku,
        String name,
        String category,
        int quantityOnHand,
        int reorderLevel,
        double avgDailyUsage,
        Double daysOfCover,
        String urgency,
        int suggestedOrderQuantity,
        BigDecimal estimatedCost) { }
