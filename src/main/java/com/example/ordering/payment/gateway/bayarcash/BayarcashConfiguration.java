package com.example.ordering.payment.gateway.bayarcash;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BayarcashProperties.class)
@ConditionalOnProperty(prefix = "app.payment.bayarcash", name = "enabled", havingValue = "true")
public class BayarcashConfiguration {

    @Bean
    BayarcashPaymentGateway bayarcashPaymentGateway(
        ObjectMapper objectMapper,
        BayarcashProperties properties
    ) {
        Duration connectTimeout = requirePositive(properties.connectTimeout(), "connect timeout");
        Duration readTimeout = requirePositive(properties.readTimeout(), "read timeout");
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(connectTimeout)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        RestClient restClient = RestClient.builder()
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + requireText(properties.apiToken(), "API token"))
            .defaultHeader(HttpHeaders.ACCEPT, "application/json")
            .build();
        return new BayarcashPaymentGateway(objectMapper, restClient, properties);
    }

    private Duration requirePositive(Duration value, String label) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalStateException("Bayarcash " + label + " must be positive");
        }
        return value;
    }

    private String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Bayarcash " + label + " must be configured");
        }
        return value.trim();
    }
}
