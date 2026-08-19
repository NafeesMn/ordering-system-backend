package com.example.ordering.payment.service;

import com.example.ordering.common.exception.PaymentGatewayException;
import com.example.ordering.payment.domain.Payment;
import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentGatewayRegistry;
import com.example.ordering.payment.gateway.PaymentRequest;
import com.example.ordering.payment.gateway.PaymentSession;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentLifecycleService lifecycleService;

    public PaymentService(PaymentGatewayRegistry gatewayRegistry, PaymentLifecycleService lifecycleService) {
        this.gatewayRegistry = gatewayRegistry;
        this.lifecycleService = lifecycleService;
    }

    public PaymentResponse initiate(UUID userPublicId, String orderNumber) {
        PaymentGateway gateway = gatewayRegistry.defaultGateway();
        Payment payment = lifecycleService.begin(userPublicId, orderNumber, gateway.provider());
        log.atInfo()
            .addKeyValue("event", "payment_initiated")
            .addKeyValue("paymentId", payment.getPublicId())
            .addKeyValue("orderNumber", orderNumber)
            .addKeyValue("provider", gateway.provider())
            .log("Payment initiated");
        PaymentSession session;
        try {
            session = gateway.createPayment(new PaymentRequest(
                payment.getPublicId(),
                orderNumber,
                payment.getAmount(),
                payment.getCurrency(),
                payment.getOrder().getUser().getName(),
                payment.getOrder().getUser().getEmail()
            ));
        } catch (RuntimeException exception) {
            if (!isAmbiguousGatewayResult(exception)) {
                lifecycleService.failInitiation(payment.getPublicId(), gateway.provider());
            }
            if (exception instanceof PaymentGatewayException gatewayException) {
                throw gatewayException;
            }
            throw new PaymentGatewayException(
                "PAYMENT_GATEWAY_ERROR",
                "Payment provider could not create a payment session",
                exception
            );
        }
        return lifecycleService.activate(payment.getPublicId(), session);
    }

    public PaymentResponse find(UUID userPublicId, UUID paymentId) {
        return lifecycleService.findOwned(userPublicId, paymentId);
    }

    private boolean isAmbiguousGatewayResult(RuntimeException exception) {
        return exception instanceof PaymentGatewayException gatewayException
            && "PAYMENT_GATEWAY_RESULT_UNKNOWN".equals(gatewayException.getCode());
    }
}
