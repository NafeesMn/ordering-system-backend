package com.example.ordering.cart.repository;

import com.example.ordering.cart.domain.CartItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @Query("""
        SELECT ci FROM CartItem ci
        JOIN FETCH ci.product p
        JOIN FETCH p.category
        WHERE ci.cart.id = :cartId
        ORDER BY ci.id
        """)
    List<CartItem> findDetailedByCartId(@Param("cartId") Long cartId);

    Optional<CartItem> findByCartIdAndProductId(Long cartId, Long productId);

    Optional<CartItem> findByPublicIdAndCartUserPublicId(UUID publicId, UUID userPublicId);
}
