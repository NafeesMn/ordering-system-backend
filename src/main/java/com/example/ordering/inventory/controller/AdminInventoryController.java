package com.example.ordering.inventory.controller;

import com.example.ordering.common.response.PageResponse;
import com.example.ordering.inventory.dto.InventoryResponse;
import com.example.ordering.inventory.dto.UpdateInventoryRequest;
import com.example.ordering.inventory.service.AdminInventoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/admin/inventory")
@SecurityRequirement(name = "bearerAuth")
public class AdminInventoryController {

    private final AdminInventoryService inventoryService;

    public AdminInventoryController(AdminInventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    @Operation(summary = "List inventory for administration")
    public PageResponse<InventoryResponse> findInventory(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @RequestParam(defaultValue = "") String search
    ) {
        return inventoryService.findInventory(page, size, search);
    }

    @PutMapping("/{productId}")
    @Operation(summary = "Replace product stock using an optimistic version")
    public InventoryResponse replaceQuantity(
        @PathVariable UUID productId,
        @Valid @RequestBody UpdateInventoryRequest request
    ) {
        return inventoryService.replaceQuantity(productId, request);
    }
}
