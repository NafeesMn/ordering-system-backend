package com.example.ordering.order.repository;

import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderStatus;
import java.util.Collection;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    Page<CustomerOrder> findByUserPublicId(UUID userPublicId, Pageable pageable);

    Optional<CustomerOrder> findByOrderNumberAndUserPublicId(String orderNumber, UUID userPublicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o FROM CustomerOrder o
        JOIN FETCH o.user
        WHERE o.orderNumber = :orderNumber AND o.user.publicId = :userPublicId
        """)
    Optional<CustomerOrder> findOwnedForUpdate(
        @Param("orderNumber") String orderNumber,
        @Param("userPublicId") UUID userPublicId
    );

    @Query(
        value = """
            SELECT o FROM CustomerOrder o
            JOIN FETCH o.user u
            WHERE (:search = ''
                   OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:status IS NULL OR o.orderStatus = :status)
            """,
        countQuery = """
            SELECT COUNT(o) FROM CustomerOrder o
            JOIN o.user u
            WHERE (:search = ''
                   OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:status IS NULL OR o.orderStatus = :status)
            """
    )
    Page<CustomerOrder> findAdminOrders(
        @Param("search") String search,
        @Param("status") OrderStatus status,
        Pageable pageable
    );

    @Query("SELECT o FROM CustomerOrder o JOIN FETCH o.user WHERE o.orderNumber = :orderNumber")
    Optional<CustomerOrder> findAdminByOrderNumber(@Param("orderNumber") String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM CustomerOrder o JOIN FETCH o.user WHERE o.orderNumber = :orderNumber")
    Optional<CustomerOrder> findAdminForUpdate(@Param("orderNumber") String orderNumber);

    long countByOrderStatus(OrderStatus status);

    long countByOrderStatusIn(Collection<OrderStatus> statuses);

    @Query("SELECT o FROM CustomerOrder o JOIN FETCH o.user ORDER BY o.createdAt DESC")
    List<CustomerOrder> findRecent(Pageable pageable);
}
