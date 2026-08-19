package com.example.ordering.payment.repository;

import com.example.ordering.payment.domain.Payment;
import com.example.ordering.order.domain.PaymentStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p JOIN FETCH p.order WHERE p.publicId = :publicId")
    Optional<Payment> findByPublicIdForUpdate(@Param("publicId") UUID publicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.order
        WHERE p.provider = :provider AND p.providerTransactionId = :transactionId
        """)
    Optional<Payment> findByProviderTransactionForUpdate(
        @Param("provider") String provider,
        @Param("transactionId") String transactionId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.order o
        WHERE p.provider = :provider AND o.orderNumber = :orderNumber
        """)
    Optional<Payment> findByProviderOrderNumberForUpdate(
        @Param("provider") String provider,
        @Param("orderNumber") String orderNumber
    );

    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.order o
        WHERE p.publicId = :publicId AND o.user.publicId = :userPublicId
        """)
    Optional<Payment> findOwnedByPublicId(
        @Param("publicId") UUID publicId,
        @Param("userPublicId") UUID userPublicId
    );

    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.order o
        WHERE p.provider = :provider
          AND p.providerTransactionId = :transactionId
          AND o.user.publicId = :userPublicId
        """)
    Optional<Payment> findOwnedByProviderTransaction(
        @Param("provider") String provider,
        @Param("transactionId") String transactionId,
        @Param("userPublicId") UUID userPublicId
    );

    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM Payment p WHERE p.status = :status")
    BigDecimal sumAmountByStatus(@Param("status") PaymentStatus status);
}
