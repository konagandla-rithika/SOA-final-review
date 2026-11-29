package com.hospitality.room.controller;

import com.hospitality.room.dto.ReplenishmentSuggestion;
import com.hospitality.room.dto.StayConsumptionRequest;
import com.hospitality.room.dto.StayConsumptionResponse;
import com.hospitality.room.service.ReplenishmentService;
import com.hospitality.room.service.StayConsumptionService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock automation: stay-driven deductions and the replenishment report. Both paths sit under
 * /api/inventory, so the gateway's existing ADMIN/STAFF rule already protects them.
 */
@RestController
@RequestMapping("/api/inventory")
public class StockAutomationController {

    private final StayConsumptionService stayConsumptionService;
    private final ReplenishmentService replenishmentService;

    public StockAutomationController(StayConsumptionService stayConsumptionService,
                                     ReplenishmentService replenishmentService) {
        this.stayConsumptionService = stayConsumptionService;
        this.replenishmentService = replenishmentService;
    }

    /** Called by reservation-service at check-out. */
    @PostMapping("/consume-stay")
    public StayConsumptionResponse consumeStay(@Valid @RequestBody StayConsumptionRequest request,
                                               @RequestHeader(value = "X-User-Name", defaultValue = "system") String actor) {
        return stayConsumptionService.consumeForStay(request, actor);
    }

    @GetMapping("/replenishment")
    public List<ReplenishmentSuggestion> replenishment(
            @RequestParam(defaultValue = "false") boolean onlyActionable) {
        return replenishmentService.suggestions(onlyActionable);
    }
}
