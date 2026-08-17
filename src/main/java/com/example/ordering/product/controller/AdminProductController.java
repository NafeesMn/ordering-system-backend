package com.example.ordering.product.controller;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.common.response.PageResponse;
import com.example.ordering.product.dto.AdminProductResponse;
import com.example.ordering.product.dto.CreateProductRequest;
import com.example.ordering.product.dto.UpdateProductRequest;
import com.example.ordering.product.dto.UpdateProductStatusRequest;
import com.example.ordering.product.service.AdminProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/admin/products")
@SecurityRequirement(name = "bearerAuth")
public class AdminProductController {

    private final AdminProductService productService;

    public AdminProductController(AdminProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "List all products for administration")
    public PageResponse<AdminProductResponse> find(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @RequestParam(defaultValue = "") String search,
        @RequestParam(required = false) CatalogStatus status
    ) {
        return productService.find(page, size, search, status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a product and its inventory")
    public AdminProductResponse create(@Valid @RequestBody CreateProductRequest request) {
        return productService.create(request);
    }

    @PutMapping("/{productId}")
    @Operation(summary = "Update a product")
    public AdminProductResponse update(
        @PathVariable UUID productId,
        @Valid @RequestBody UpdateProductRequest request
    ) {
        return productService.update(productId, request);
    }

    @PatchMapping("/{productId}/status")
    @Operation(summary = "Enable or disable a product")
    public AdminProductResponse changeStatus(
        @PathVariable UUID productId,
        @Valid @RequestBody UpdateProductStatusRequest request
    ) {
        return productService.changeStatus(productId, request.status());
    }
}
