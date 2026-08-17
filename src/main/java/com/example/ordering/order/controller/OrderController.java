package com.example.ordering.order.controller;

import com.example.ordering.common.response.PageResponse;
import com.example.ordering.order.dto.OrderDetailResponse;
import com.example.ordering.order.dto.OrderSummaryResponse;
import com.example.ordering.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/orders")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an order from the authenticated customer's cart")
    public OrderDetailResponse createOrder(@AuthenticationPrincipal Jwt jwt) {
        return orderService.createOrder(subject(jwt));
    }

    @GetMapping
    @Operation(summary = "List the authenticated customer's orders")
    public PageResponse<OrderSummaryResponse> findOrders(
        @AuthenticationPrincipal Jwt jwt,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return orderService.findOrders(subject(jwt), page, size);
    }

    @GetMapping("/{orderNumber}")
    @Operation(summary = "Get one owned order")
    public OrderDetailResponse findOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderNumber) {
        return orderService.findOrder(subject(jwt), orderNumber);
    }

    @PostMapping("/{orderNumber}/cancel")
    @Operation(summary = "Cancel an owned order when its state permits")
    public OrderDetailResponse cancelOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderNumber) {
        return orderService.cancelOrder(subject(jwt), orderNumber);
    }

    private UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
