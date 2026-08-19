package com.example.ordering.payment.controller;

import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.service.SandboxPaymentSimulationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("demo")
@ConditionalOnProperty(prefix = "app.payment.sandbox", name = "enabled", havingValue = "true")
@RestController
@RequestMapping("/api/v1/sandbox/payments")
@SecurityRequirement(name = "bearerAuth")
public class SandboxPaymentController {

    private final SandboxPaymentSimulationService simulationService;

    public SandboxPaymentController(SandboxPaymentSimulationService simulationService) {
        this.simulationService = simulationService;
    }

    @PostMapping("/{providerTransactionId}/success")
    @Operation(summary = "Simulate a signed successful sandbox webhook in the demo profile")
    public PaymentResponse succeed(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable String providerTransactionId
    ) {
        return simulationService.simulate(subject(jwt), providerTransactionId, true);
    }

    @PostMapping("/{providerTransactionId}/failure")
    @Operation(summary = "Simulate a signed failed sandbox webhook in the demo profile")
    public PaymentResponse fail(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable String providerTransactionId
    ) {
        return simulationService.simulate(subject(jwt), providerTransactionId, false);
    }

    private UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
