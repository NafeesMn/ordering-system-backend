package com.example.ordering.payment.gateway.bayarcash;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

class BayarcashConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withUserConfiguration(BayarcashConfiguration.class)
        .withBean(ObjectMapper.class, ObjectMapper::new)
        .withPropertyValues(
            "app.payment.bayarcash.enabled=true",
            "app.payment.bayarcash.base-url=https://api.console.bayarcash-sandbox.com/v3",
            "app.payment.bayarcash.api-token=test-token",
            "app.payment.bayarcash.secret-key=test-secret",
            "app.payment.bayarcash.portal-key=test-portal",
            "app.payment.bayarcash.payment-channel=1",
            "app.payment.bayarcash.return-url=http://localhost:5173/payment/result",
            "app.payment.bayarcash.callback-url=https://merchant.example.test/api/v1/webhooks/payments/bayarcash",
            "app.payment.bayarcash.checkout-host=console.bayarcash-sandbox.com",
            "app.payment.bayarcash.connect-timeout=PT1S",
            "app.payment.bayarcash.read-timeout=PT2S"
        );

    @Test
    void bindsSandboxConfigurationAndRegistersGateway() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(BayarcashPaymentGateway.class);
            assertThat(context.getBean(BayarcashPaymentGateway.class).provider()).isEqualTo("bayarcash");
        });
    }
}
