package com.example.ordering.payment.webhook;

import com.example.ordering.common.exception.InvalidPaymentStateException;
import com.example.ordering.common.exception.ResourceNotFoundException;
import com.example.ordering.common.metrics.BusinessMetrics;
import com.example.ordering.order.domain.CustomerOrder;
import com.example.ordering.order.domain.OrderStatus;
import com.example.ordering.order.domain.OrderStatusHistory;
import com.example.ordering.order.domain.PaymentStatus;
import com.example.ordering.order.repository.OrderStatusHistoryRepository;
import com.example.ordering.order.service.OrderInventoryAllocationService;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.domain.PaymentTransaction;
import com.example.ordering.payment.dto.PaymentWebhookResponse;
import com.example.ordering.payment.gateway.VerifiedWebhook;
import com.example.ordering.payment.gateway.WebhookOutcome;
import com.example.ordering.payment.repository.PaymentRepository;
import com.example.ordering.payment.repository.PaymentTransactionRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentWebhookProcessor {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookProcessor.class);

    private final PaymentRepository paymentRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderInventoryAllocationService inventoryAllocationService;
    private final BusinessMetrics businessMetrics;

    public PaymentWebhookProcessor(
        PaymentRepository paymentRepository,
        PaymentTransactionRepository transactionRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderInventoryAllocationService inventoryAllocationService,
        BusinessMetrics businessMetrics
    ) {
        this.paymentRepository = paymentRepository;
        this.transactionRepository = transactionRepository;
        this.historyRepository = historyRepository;
        this.inventoryAllocationService = inventoryAllocationService;
        this.businessMetrics = businessMetrics;
    }

    @Transactional
    public PaymentWebhookResponse process(String provider, VerifiedWebhook webhook) {
        Payment payment = findPayment(provider, webhook);

        var existingEvent = transactionRepository.findByProviderEventId(webhook.providerEventId());
        if (existingEvent.isPresent()) {
            if (!existingEvent.orElseThrow().getPaymentId().equals(payment.getId())) {
                throw new InvalidPaymentStateException(
                    "PAYMENT_EVENT_CONFLICT",
                    "Provider event identity is already associated with another payment"
                );
            }
            log.atInfo()
                .addKeyValue("event", "payment_webhook_duplicate")
                .addKeyValue("provider", provider)
                .addKeyValue("providerEventId", webhook.providerEventId())
                .addKeyValue("paymentId", payment.getPublicId())
                .log("Duplicate payment webhook ignored");
            return response(webhook, payment, true);
        }
        validateMoney(payment, webhook);
        validateOrderReference(payment, webhook);

        CustomerOrder order = payment.getOrder();
        boolean terminalStateProtected = isTerminal(payment.getStatus());
        if (terminalStateProtected) {
            log.atInfo()
                .addKeyValue("event", "payment_webhook_terminal_state")
                .addKeyValue("provider", provider)
                .addKeyValue("providerEventId", webhook.providerEventId())
                .addKeyValue("paymentId", payment.getPublicId())
                .addKeyValue("paymentStatus", payment.getStatus())
                .log("Payment webhook cannot change a terminal payment");
        } else if (webhook.outcome() == WebhookOutcome.SUCCESS) {
            payment.succeed();
            OrderStatus previous = order.confirmPayment();
            historyRepository.save(new OrderStatusHistory(
                order, previous, OrderStatus.PAYMENT_CONFIRMED, "PAYMENT:" + provider
            ));
            businessMetrics.paymentSucceeded();
        } else if (webhook.outcome() == WebhookOutcome.FAILED) {
            payment.fail();
            OrderStatus previous = order.failPayment();
            inventoryAllocationService.restore(order);
            historyRepository.save(new OrderStatusHistory(
                order, previous, OrderStatus.CANCELLED, "PAYMENT:" + provider
            ));
            businessMetrics.paymentFailed();
        } else if (webhook.outcome() == WebhookOutcome.CANCELLED) {
            payment.cancel();
            OrderStatus previous = order.cancelPayment();
            inventoryAllocationService.restore(order);
            historyRepository.save(new OrderStatusHistory(
                order, previous, OrderStatus.CANCELLED, "PAYMENT:" + provider
            ));
            businessMetrics.paymentFailed();
        }

        paymentRepository.save(payment);
        String result = "{\"result\":\""
            + (terminalStateProtected ? "IGNORED_TERMINAL" : webhook.outcome())
            + "\"}";
        transactionRepository.saveAndFlush(new PaymentTransaction(
            payment,
            webhook.providerEventId(),
            webhook.eventType(),
            webhook.auditPayload(),
            result
        ));
        log.atInfo()
            .addKeyValue("event", "payment_webhook_processed")
            .addKeyValue("provider", provider)
            .addKeyValue("providerEventId", webhook.providerEventId())
            .addKeyValue("outcome", webhook.outcome())
            .addKeyValue("paymentId", payment.getPublicId())
            .addKeyValue("orderNumber", order.getOrderNumber())
            .log("Payment webhook processed");
        return response(webhook, payment, false);
    }

    private Payment findPayment(String provider, VerifiedWebhook webhook) {
        Optional<Payment> payment = paymentRepository.findByProviderTransactionForUpdate(
            provider, webhook.providerTransactionId()
        );
        if (payment.isEmpty() && webhook.orderNumber() != null && !webhook.orderNumber().isBlank()) {
            payment = paymentRepository.findByProviderOrderNumberForUpdate(provider, webhook.orderNumber());
        }
        return payment.orElseThrow(() -> new ResourceNotFoundException(
            "PAYMENT_NOT_FOUND",
            "No payment matches the provider callback"
        ));
    }

    private void validateMoney(Payment payment, VerifiedWebhook webhook) {
        if (payment.getAmount().compareTo(webhook.amount()) != 0
            || !payment.getCurrency().equals(webhook.currency())) {
            throw new InvalidPaymentStateException(
                "PAYMENT_AMOUNT_MISMATCH",
                "Webhook amount or currency does not match the payment"
            );
        }
    }

    private void validateOrderReference(Payment payment, VerifiedWebhook webhook) {
        if (webhook.orderNumber() != null
            && !webhook.orderNumber().isBlank()
            && !payment.getOrder().getOrderNumber().equals(webhook.orderNumber())) {
            throw new InvalidPaymentStateException(
                "PAYMENT_ORDER_MISMATCH",
                "Webhook order reference does not match the payment"
            );
        }
    }

    private boolean isTerminal(PaymentStatus status) {
        return status == PaymentStatus.SUCCESS
            || status == PaymentStatus.FAILED
            || status == PaymentStatus.CANCELLED
            || status == PaymentStatus.REFUNDED;
    }

    private PaymentWebhookResponse response(VerifiedWebhook webhook, Payment payment, boolean duplicate) {
        return new PaymentWebhookResponse(
            webhook.providerEventId(), payment.getPublicId(), payment.getStatus(),
            payment.getOrder().getOrderStatus(), duplicate
        );
    }
}
