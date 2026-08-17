package com.example.ordering.category.repository;

import com.example.ordering.category.domain.Category;
import com.example.ordering.category.domain.CatalogStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    Optional<Category> findByPublicId(UUID publicId);

    List<Category> findAllByStatusOrderByNameAsc(CatalogStatus status);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Query("""
        SELECT c FROM Category c
        WHERE (:search = '' OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%')))
          AND (:status IS NULL OR c.status = :status)
        """)
    Page<Category> findAdminCategories(
        @Param("search") String search,
        @Param("status") CatalogStatus status,
        Pageable pageable
    );
}
