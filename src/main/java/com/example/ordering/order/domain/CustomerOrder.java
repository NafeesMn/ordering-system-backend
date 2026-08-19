package com.example.ordering.order.domain;

import com.example.ordering.common.exception.InvalidOrderStateException;
import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "orders")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, unique = true, updatable = false, length = 32)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal subtotal;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal tax;

    @Column(name = "delivery_fee", nullable = false, precision = 19, scale = 2)
    private BigDecimal deliveryFee;

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_status", nullable = false, length = 30)
    private OrderStatus orderStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 30)
    private PaymentStatus paymentStatus;

    @Column(name = "inventory_deducted", nullable = false)
    private boolean inventoryDeducted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected CustomerOrder() {
    }

    public CustomerOrder(
        String orderNumber,
        User user,
        BigDecimal subtotal,
        BigDecimal tax,
        BigDecimal deliveryFee,
        BigDecimal totalAmount,
        String currency
    ) {
        this.orderNumber = orderNumber;
        this.user = user;
        this.subtotal = subtotal;
        this.tax = tax;
        this.deliveryFee = deliveryFee;
        this.totalAmount = totalAmount;
        this.currency = currency;
        this.orderStatus = OrderStatus.PENDING_PAYMENT;
        this.paymentStatus = PaymentStatus.PENDING;
        this.inventoryDeducted = true;
    }

    public Long getId() {
        return id;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public User getUser() {
        return user;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getTax() {
        return tax;
    }

    public BigDecimal getDeliveryFee() {
        return deliveryFee;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public OrderStatus getOrderStatus() {
        return orderStatus;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public boolean isInventoryDeducted() {
        return inventoryDeducted;
    }

    public void beginPayment() {
        if (orderStatus != OrderStatus.PENDING_PAYMENT || paymentStatus != PaymentStatus.PENDING) {
            throw new InvalidPaymentStateException(
                "INVALID_PAYMENT_STATE",
                "Payment can only be initiated for an unpaid order"
            );
        }
        paymentStatus = PaymentStatus.PROCESSING;
    }

    public OrderStatus confirmPayment() {
        if (orderStatus != OrderStatus.PENDING_PAYMENT || paymentStatus != PaymentStatus.PROCESSING) {
            throw new InvalidPaymentStateException(
                "INVALID_PAYMENT_STATE",
                "This order cannot accept a successful payment"
            );
        }
        OrderStatus previous = orderStatus;
        orderStatus = OrderStatus.PAYMENT_CONFIRMED;
        paymentStatus = PaymentStatus.SUCCESS;
        return previous;
    }

    public OrderStatus failPayment() {
        if (orderStatus != OrderStatus.PENDING_PAYMENT || paymentStatus != PaymentStatus.PROCESSING) {
            throw new InvalidPaymentStateException(
                "INVALID_PAYMENT_STATE",
                "This order cannot accept a failed payment"
            );
        }
        OrderStatus previous = orderStatus;
        orderStatus = OrderStatus.CANCELLED;
        paymentStatus = PaymentStatus.FAILED;
        return previous;
    }

    public OrderStatus cancelPayment() {
        if (orderStatus != OrderStatus.PENDING_PAYMENT || paymentStatus != PaymentStatus.PROCESSING) {
            throw new InvalidPaymentStateException(
                "INVALID_PAYMENT_STATE",
                "This order cannot accept a cancelled payment"
            );
        }
        OrderStatus previous = orderStatus;
        orderStatus = OrderStatus.CANCELLED;
        paymentStatus = PaymentStatus.CANCELLED;
        return previous;
    }

    public void markInventoryRestored() {
        if (!inventoryDeducted) {
            throw new InvalidOrderStateException(
                "INVENTORY_ALREADY_RESTORED",
                "Inventory for this order was already restored"
            );
        }
        inventoryDeducted = false;
    }

    public OrderStatus cancel() {
        if (orderStatus != OrderStatus.PENDING_PAYMENT || paymentStatus != PaymentStatus.PENDING) {
            throw new InvalidOrderStateException(
                "INVALID_ORDER_STATE",
                "Only an order without payment processing can be cancelled"
            );
        }
        OrderStatus previous = orderStatus;
        orderStatus = OrderStatus.CANCELLED;
        paymentStatus = PaymentStatus.CANCELLED;
        return previous;
    }

    public OrderStatus advanceTo(OrderStatus target) {
        OrderStatus expected = nextFulfillmentStatus();
        if (paymentStatus != PaymentStatus.SUCCESS || expected == null || target != expected) {
            throw new InvalidOrderStateException(
                "INVALID_ORDER_STATE",
                expected == null
                    ? "This order has no available fulfillment transition"
                    : "The next allowed order status is " + expected
            );
        }
        OrderStatus previous = orderStatus;
        orderStatus = target;
        return previous;
    }

    public OrderStatus nextFulfillmentStatus() {
        return switch (orderStatus) {
            case PAYMENT_CONFIRMED -> OrderStatus.PREPARING;
            case PREPARING -> OrderStatus.READY;
            case READY -> OrderStatus.COMPLETED;
            default -> null;
        };
    }

    @PrePersist
    void beforeInsert() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
}
