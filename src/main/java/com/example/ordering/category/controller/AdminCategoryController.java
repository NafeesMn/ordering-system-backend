package com.example.ordering.category.controller;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.dto.AdminCategoryResponse;
import com.example.ordering.category.dto.CreateCategoryRequest;
import com.example.ordering.category.dto.UpdateCatalogStatusRequest;
import com.example.ordering.category.dto.UpdateCategoryRequest;
import com.example.ordering.category.service.AdminCategoryService;
import com.example.ordering.common.response.PageResponse;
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
@RequestMapping("/api/v1/admin/categories")
@SecurityRequirement(name = "bearerAuth")
public class AdminCategoryController {

    private final AdminCategoryService categoryService;

    public AdminCategoryController(AdminCategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @Operation(summary = "List all categories for administration")
    public PageResponse<AdminCategoryResponse> find(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
        @RequestParam(defaultValue = "") String search,
        @RequestParam(required = false) CatalogStatus status
    ) {
        return categoryService.find(page, size, search, status);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a category")
    public AdminCategoryResponse create(@Valid @RequestBody CreateCategoryRequest request) {
        return categoryService.create(request);
    }

    @PutMapping("/{categoryId}")
    @Operation(summary = "Update a category")
    public AdminCategoryResponse update(
        @PathVariable UUID categoryId,
        @Valid @RequestBody UpdateCategoryRequest request
    ) {
        return categoryService.update(categoryId, request);
    }

    @PatchMapping("/{categoryId}/status")
    @Operation(summary = "Enable or disable a category")
    public AdminCategoryResponse changeStatus(
        @PathVariable UUID categoryId,
        @Valid @RequestBody UpdateCatalogStatusRequest request
    ) {
        return categoryService.changeStatus(categoryId, request.status());
    }
}
