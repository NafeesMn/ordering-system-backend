package com.example.ordering.category.service;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.category.dto.CategoryResponse;
import com.example.ordering.category.repository.CategoryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> findActiveCategories() {
        return categoryRepository.findAllByStatusOrderByNameAsc(CatalogStatus.ACTIVE).stream()
            .map(category -> new CategoryResponse(category.getPublicId(), category.getName()))
            .toList();
    }
}
