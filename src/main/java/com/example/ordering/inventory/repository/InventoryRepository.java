package com.example.ordering.inventory.repository;

import com.example.ordering.inventory.domain.Inventory;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    @Query("SELECT i FROM Inventory i WHERE i.product.id = :productId")
    Optional<Inventory> findForProduct(@Param("productId") Long productId);

    @Query("SELECT i FROM Inventory i WHERE i.product.id IN :productIds ORDER BY i.product.id")
    List<Inventory> findForProducts(@Param("productIds") Collection<Long> productIds);

    @Query(
        value = """
            SELECT i FROM Inventory i
            JOIN FETCH i.product p
            JOIN FETCH p.category
            WHERE :search = '' OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
            """,
        countQuery = """
            SELECT COUNT(i) FROM Inventory i
            JOIN i.product p
            WHERE :search = '' OR LOWER(p.name) LIKE LOWER(CONCAT('%', :search, '%'))
            """
    )
    Page<Inventory> findAdminInventory(@Param("search") String search, Pageable pageable);

    @Query("""
        SELECT i FROM Inventory i
        JOIN FETCH i.product p
        JOIN FETCH p.category
        WHERE p.publicId = :productPublicId
        """)
    Optional<Inventory> findDetailedForProduct(@Param("productPublicId") java.util.UUID productPublicId);
}
