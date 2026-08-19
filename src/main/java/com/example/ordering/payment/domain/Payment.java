package com.example.ordering.payment.domain;

import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.payment.gateway.PaymentSession;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private CustomerOrder order;

    @Column(nullable = false, length = 50)
    private String provider;

    @Column(name = "provider_transaction_id", unique = true, length = 120)
    private String providerTransactionId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PaymentStatus status;

    @Column(name = "checkout_url", length = 1000)
    private String checkoutUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Payment() {
    }

    public Payment(CustomerOrder order, String provider) {
        this.order = order;
        this.provider = provider;
        this.amount = order.getTotalAmount();
        this.currency = order.getCurrency();
        this.status = PaymentStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public CustomerOrder getOrder() {
        return order;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderTransactionId() {
        return providerTransactionId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void activate(PaymentSession session) {
        if (session.providerTransactionId() == null || session.providerTransactionId().isBlank()
            || session.paymentUrl() == null || session.paymentUrl().isBlank()) {
            throw new IllegalArgumentException("Payment session must include transaction identity and URL");
        }
        if (providerTransactionId != null || checkoutUrl != null) {
            if (session.providerTransactionId().equals(providerTransactionId)
                && session.paymentUrl().equals(checkoutUrl)) {
                return;
            }
            throw invalidState("Payment already has a different provider session");
        }
        providerTransactionId = session.providerTransactionId();
        checkoutUrl = session.paymentUrl();
        if (status == PaymentStatus.PENDING) {
            status = PaymentStatus.PROCESSING;
        }
    }

    public void succeed() {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw invalidState("Only a pending or processing payment can succeed");
        }
        status = PaymentStatus.SUCCESS;
    }

    public void fail() {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw invalidState("Only a pending or processing payment can fail");
        }
        status = PaymentStatus.FAILED;
    }

    public void cancel() {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw invalidState("Only a pending or processing payment can be cancelled");
        }
        status = PaymentStatus.CANCELLED;
    }

    private InvalidPaymentStateException invalidState(String message) {
        return new InvalidPaymentStateException("INVALID_PAYMENT_STATE", message);
    }

    @PrePersist
    void beforeInsert() {
        if (publicId == null) {
            publicId = UUID.randomUUID();
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void beforeUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
}
