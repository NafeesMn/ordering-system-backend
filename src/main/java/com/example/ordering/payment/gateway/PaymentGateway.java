package com.example.ordering.payment.gateway;

import java.util.Map;

public interface PaymentGateway {

    String provider();

    PaymentSession createPayment(PaymentRequest request);

    RefundResult refund(RefundRequest request);

    VerifiedWebhook verifyWebhook(String payload, Map<String, String> headers);
}
