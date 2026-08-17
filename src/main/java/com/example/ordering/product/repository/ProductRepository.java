package com.example.ordering.product.repository;

import com.example.ordering.category.domain.CatalogStatus;
import com.example.ordering.product.domain.Product;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query(
        value = """
            SELECT p FROM Product p
            JOIN FETCH p.category c
            WHERE p.status = :status
              AND c.status = :status
              AND (:search = ''
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:categoryPublicId IS NULL OR c.publicId = :categoryPublicId)
            """,
        countQuery = """
            SELECT COUNT(p) FROM Product p
            JOIN p.category c
            WHERE p.status = :status
              AND c.status = :status
              AND (:search = ''
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:categoryPublicId IS NULL OR c.publicId = :categoryPublicId)
            """
    )
    Page<Product> findCatalog(
        @Param("status") CatalogStatus status,
        @Param("search") String search,
        @Param("categoryPublicId") UUID categoryPublicId,
        Pageable pageable
    );

    @Query("""
        SELECT p FROM Product p
        JOIN FETCH p.category c
        WHERE p.publicId = :publicId
          AND p.status = :status
          AND c.status = :status
        """)
    Optional<Product> findCatalogProduct(
        @Param("publicId") UUID publicId,
        @Param("status") CatalogStatus status
    );

    @Query(
        value = """
            SELECT p FROM Product p
            JOIN FETCH p.category c
            WHERE (:search = ''
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:status IS NULL OR p.status = :status)
            """,
        countQuery = """
            SELECT COUNT(p) FROM Product p
            WHERE (:search = ''
                   OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:status IS NULL OR p.status = :status)
            """
    )
    Page<Product> findAdminProducts(
        @Param("search") String search,
        @Param("status") CatalogStatus status,
        Pageable pageable
    );

    @Query("SELECT p FROM Product p JOIN FETCH p.category WHERE p.publicId = :publicId")
    Optional<Product> findAdminProduct(@Param("publicId") UUID publicId);
}
