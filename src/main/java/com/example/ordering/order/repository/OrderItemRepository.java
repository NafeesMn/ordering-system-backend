package com.example.ordering.order.repository;

import com.example.ordering.order.domain.OrderItem;
import com.example.ordering.order.domain.PaymentStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    @Query("""
        SELECT oi FROM OrderItem oi
        JOIN FETCH oi.product
        WHERE oi.order.id = :orderId
        ORDER BY oi.id
        """)
    List<OrderItem> findDetailedByOrderId(@Param("orderId") Long orderId);

    @Query("""
        SELECT oi.product.publicId AS productId,
               oi.productName AS productName,
               SUM(oi.quantity) AS quantitySold,
               SUM(oi.subtotal) AS revenue
        FROM OrderItem oi
        WHERE oi.order.paymentStatus = :paymentStatus
        GROUP BY oi.product.publicId, oi.productName
        ORDER BY SUM(oi.quantity) DESC, oi.productName ASC
        """)
    List<TopSellingProductView> findTopSelling(
        @Param("paymentStatus") PaymentStatus paymentStatus,
        Pageable pageable
    );
}
