package com.example.ordering.payment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.ordering.payment.gateway.PaymentGateway;
import com.example.ordering.payment.gateway.PaymentGatewayRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentGatewayRegistryTest {

    @Test
    void rejectsDisabledDefaultProviderAtStartup() {
        PaymentGateway sandbox = mock(PaymentGateway.class);
        when(sandbox.provider()).thenReturn("sandbox");

        assertThatThrownBy(() -> new PaymentGatewayRegistry(List.of(sandbox), "bayarcash"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("bayarcash", "not enabled");
    }
}
