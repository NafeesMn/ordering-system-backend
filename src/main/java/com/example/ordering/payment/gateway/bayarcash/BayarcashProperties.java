package com.example.ordering.payment.gateway.bayarcash;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment.bayarcash")
public record BayarcashProperties(
    boolean enabled,
    URI baseUrl,
    String apiToken,
    String secretKey,
    String portalKey,
    int paymentChannel,
    URI returnUrl,
    URI callbackUrl,
    String checkoutHost,
    Duration connectTimeout,
    Duration readTimeout
) {
}
