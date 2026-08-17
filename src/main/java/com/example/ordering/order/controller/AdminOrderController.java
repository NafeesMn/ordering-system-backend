package com.example.ordering.order.controller;

import com.example.ordering.common.response.PageResponse;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.dto.AdminOrderDetailResponse;
import com.example.ordering.order.dto.AdminOrderSummaryResponse;
import com.example.ordering.order.dto.UpdateOrderStatusRequest;
import com.example.ordering.order.service.AdminOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/admin/orders")
@SecurityRequirement(name = "bearerAuth")
public class AdminOrderController {

    private final AdminOrderService orderService;

    public AdminOrderController(AdminOrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "Search and list all customer orders")
    public PageResponse<AdminOrderSummaryResponse> find(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @RequestParam(defaultValue = "") String search,
        @RequestParam(required = false) OrderStatus status
    ) {
        return orderService.find(page, size, search, status);
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Get a customer order with its status history")
    public AdminOrderDetailResponse find(@PathVariable String orderNumber) {
        return orderService.find(orderNumber);
    }

    @PatchMapping("/{orderNumber}/status")
    @Operation(summary = "Advance a paid order through fulfillment")
    public AdminOrderDetailResponse updateStatus(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable String orderNumber,
        @Valid @RequestBody UpdateOrderStatusRequest request
    ) {
        return orderService.updateStatus(UUID.fromString(jwt.getSubject()), orderNumber, request.status());
    }
}
