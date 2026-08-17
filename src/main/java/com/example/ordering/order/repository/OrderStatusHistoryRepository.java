package com.example.ordering.order.repository;

import com.example.ordering.order.domain.OrderStatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Long> {

    @Query("""
        SELECT h FROM OrderStatusHistory h
        WHERE h.order.id = :orderId
        ORDER BY h.createdAt, h.id
        """)
    List<OrderStatusHistory> findDetailedByOrderId(@Param("orderId") Long orderId);
}
