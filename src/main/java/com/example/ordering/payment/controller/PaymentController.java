package com.example.ordering.payment.controller;

import com.example.ordering.payment.dto.PaymentResponse;
import com.example.ordering.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearerAuth")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/orders/{orderNumber}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Initiate payment for an owned unpaid order")
    public PaymentResponse initiate(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable String orderNumber
    ) {
        return paymentService.initiate(subject(jwt), orderNumber);
    }

    @GetMapping("/payments/{paymentId}")
    @Operation(summary = "Get the authenticated customer's payment")
    public PaymentResponse find(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID paymentId) {
        return paymentService.find(subject(jwt), paymentId);
    }

    private UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
