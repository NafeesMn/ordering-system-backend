package com.example.ordering.category.service;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.domain.Category;
import com.example.ordering.category.dto.AdminCategoryResponse;
import com.example.ordering.category.dto.CreateCategoryRequest;
import com.example.ordering.category.dto.UpdateCategoryRequest;
import com.example.ordering.category.repository.CategoryRepository;
import com.example.ordering.common.exception.DuplicateResourceException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.response.PageResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminCategoryService {

    private final CategoryRepository categoryRepository;

    public AdminCategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminCategoryResponse> find(int page, int size, String search, CatalogStatus status) {
        Page<Category> categories = categoryRepository.findAdminCategories(
            normalizeSearch(search),
            status,
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name"))
        );
        return PageResponse.from(categories.map(this::toResponse));
    }

    @Transactional
    public AdminCategoryResponse create(CreateCategoryRequest request) {
        String name = normalizeName(request.name());
        ensureNameAvailable(name, null);
        return toResponse(categoryRepository.saveAndFlush(new Category(name, normalizeNullable(request.description()))));
    }

    @Transactional
    public AdminCategoryResponse update(UUID categoryId, UpdateCategoryRequest request) {
        Category category = require(categoryId);
        String name = normalizeName(request.name());
        ensureNameAvailable(name, category.getId());
        category.update(name, normalizeNullable(request.description()));
        return toResponse(categoryRepository.saveAndFlush(category));
    }

    @Transactional
    public AdminCategoryResponse changeStatus(UUID categoryId, CatalogStatus status) {
        Category category = require(categoryId);
        category.changeStatus(status);
        return toResponse(categoryRepository.saveAndFlush(category));
    }

    private Category require(UUID categoryId) {
        return categoryRepository.findByPublicId(categoryId).orElseThrow(() -> new ResourceNotFoundException(
            "CATEGORY_NOT_FOUND", "Category was not found"
        ));
    }

    private void ensureNameAvailable(String name, Long existingId) {
        boolean duplicate = existingId == null
            ? categoryRepository.existsByNameIgnoreCase(name)
            : categoryRepository.existsByNameIgnoreCaseAndIdNot(name, existingId);
        if (duplicate) {
            throw new DuplicateResourceException("CATEGORY_NAME_EXISTS", "A category with this name already exists");
        }
    }

    private AdminCategoryResponse toResponse(Category category) {
        return new AdminCategoryResponse(
            category.getPublicId(), category.getName(), category.getDescription(), category.getStatus()
        );
    }

    private String normalizeName(String value) {
        return value.trim();
    }

    private String normalizeNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String normalizeSearch(String value) {
        return value == null ? "" : value.trim();
    }
}
