package com.example.ordering.cart.repository;

import com.example.ordering.cart.domain.Cart;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartRepository extends JpaRepository<Cart, Long> {

    @Modifying
    @Query(value = """
        INSERT INTO carts (public_id, user_id)
        VALUES (:publicId, :userId)
        ON CONFLICT (user_id) DO NOTHING
        """, nativeQuery = true)
    void createIfMissing(@Param("publicId") UUID publicId, @Param("userId") Long userId);

    Optional<Cart> findByUserPublicId(UUID userPublicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Cart c WHERE c.user.publicId = :userPublicId")
    Optional<Cart> findByUserPublicIdForUpdate(@Param("userPublicId") UUID userPublicId);
}
