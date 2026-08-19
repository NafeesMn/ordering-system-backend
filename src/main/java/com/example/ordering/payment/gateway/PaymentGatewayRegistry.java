package com.example.ordering.payment.gateway;

import com.example.ordering.common.exception.ResourceNotFoundException;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaymentGatewayRegistry {

    private final Map<String, PaymentGateway> gateways;
    private final String defaultProvider;

    public PaymentGatewayRegistry(
        java.util.List<PaymentGateway> gateways,
        @Value("${app.payment.default-provider:sandbox}") String defaultProvider
    ) {
        this.gateways = gateways.stream().collect(Collectors.toUnmodifiableMap(
            gateway -> gateway.provider().toLowerCase(Locale.ROOT),
            Function.identity()
        ));
        this.defaultProvider = defaultProvider.toLowerCase(Locale.ROOT);
        if (!this.gateways.containsKey(this.defaultProvider)) {
            throw new IllegalStateException(
                "Default payment provider '" + this.defaultProvider + "' is not enabled"
            );
        }
    }

    public PaymentGateway defaultGateway() {
        return require(defaultProvider);
    }

    public PaymentGateway require(String provider) {
        PaymentGateway gateway = gateways.get(provider.toLowerCase(Locale.ROOT));
        if (gateway == null) {
            throw new ResourceNotFoundException(
                "PAYMENT_PROVIDER_NOT_FOUND",
                "Payment provider " + provider + " is not configured"
            );
        }
        return gateway;
    }
}
