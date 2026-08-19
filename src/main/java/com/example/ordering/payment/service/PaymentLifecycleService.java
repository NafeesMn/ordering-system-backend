package com.example.ordering.payment.service;

import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.OrderStatusHistory;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.order.repository.OrderRepository;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.order.service.OrderInventoryAllocationService;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.gateway.PaymentSession;
import com.example.ordering.payment.repository.PaymentRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentLifecycleService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderInventoryAllocationService inventoryAllocationService;

    public PaymentLifecycleService(
        PaymentRepository paymentRepository,
        OrderRepository orderRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderInventoryAllocationService inventoryAllocationService
    ) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.inventoryAllocationService = inventoryAllocationService;
    }

    @Transactional
    public Payment begin(UUID userPublicId, String orderNumber, String provider) {
        CustomerOrder order = orderRepository.findOwnedForUpdate(orderNumber, userPublicId)
            .orElseThrow(() -> orderNotFound(orderNumber));
        if (paymentRepository.existsByOrderId(order.getId())) {
            throw new InvalidPaymentStateException(
                "PAYMENT_ALREADY_EXISTS",
                "A payment already exists for this order"
            );
        }
        order.beginPayment();
        orderRepository.save(order);
        return paymentRepository.saveAndFlush(new Payment(order, provider));
    }

    @Transactional
    public PaymentResponse activate(UUID paymentId, PaymentSession session) {
        Payment payment = requireForUpdate(paymentId);
        payment.activate(session);
        return toResponse(paymentRepository.saveAndFlush(payment));
    }

    @Transactional
    public void failInitiation(UUID paymentId, String provider) {
        Payment payment = requireForUpdate(paymentId);
        payment.fail();
        CustomerOrder order = payment.getOrder();
        OrderStatus previous = order.failPayment();
        inventoryAllocationService.restore(order);
        historyRepository.save(new OrderStatusHistory(
            order, previous, OrderStatus.CANCELLED, "PAYMENT:" + provider
        ));
        paymentRepository.saveAndFlush(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse findOwned(UUID userPublicId, UUID paymentId) {
        Payment payment = paymentRepository.findOwnedByPublicId(paymentId, userPublicId)
            .orElseThrow(this::paymentNotFound);
        return toResponse(payment);
    }

    @Transactional(readOnly = true)
    public Payment findOwnedByProviderTransaction(
        UUID userPublicId,
        String provider,
        String providerTransactionId
    ) {
        return paymentRepository.findOwnedByProviderTransaction(provider, providerTransactionId, userPublicId)
            .orElseThrow(this::paymentNotFound);
    }

    public PaymentResponse toResponse(Payment payment) {
        String checkoutUrl = payment.getStatus() == PaymentStatus.PENDING
            || payment.getStatus() == PaymentStatus.PROCESSING
            ? payment.getCheckoutUrl()
            : null;
        return new PaymentResponse(
            payment.getPublicId(), payment.getOrder().getOrderNumber(), payment.getProvider(),
            payment.getProviderTransactionId(), payment.getAmount(), payment.getCurrency(),
            payment.getStatus(), checkoutUrl, payment.getCreatedAt(), payment.getUpdatedAt()
        );
    }

    private Payment requireForUpdate(UUID paymentId) {
        return paymentRepository.findByPublicIdForUpdate(paymentId).orElseThrow(this::paymentNotFound);
    }

    private ResourceNotFoundException orderNotFound(String orderNumber) {
        return new ResourceNotFoundException("ORDER_NOT_FOUND", "Order " + orderNumber + " was not found");
    }

    private ResourceNotFoundException paymentNotFound() {
        return new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment was not found");
    }
}
