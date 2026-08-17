package com.example.ordering.cart.controller;

import com.example.ordering.cart.dto.AddCartItemRequest;
import com.example.ordering.cart.dto.CartResponse;
import com.example.ordering.cart.dto.UpdateCartItemRequest;
import com.example.ordering.cart.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@SecurityRequirement(name = "bearerAuth")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "Get the authenticated customer's cart")
    public CartResponse getCart(@AuthenticationPrincipal Jwt jwt) {
        return cartService.getCart(subject(jwt));
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a product to the authenticated customer's cart")
    public CartResponse addItem(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddCartItemRequest request) {
        return cartService.addItem(subject(jwt), request);
    }

    @PutMapping("/items/{itemId}")
    @Operation(summary = "Replace a cart item's quantity")
    public CartResponse updateItem(
        @AuthenticationPrincipal Jwt jwt,
        @PathVariable UUID itemId,
        @Valid @RequestBody UpdateCartItemRequest request
    ) {
        return cartService.updateItem(subject(jwt), itemId, request);
    }

    @DeleteMapping("/items/{itemId}")
    @Operation(summary = "Remove a cart item")
    public CartResponse removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID itemId) {
        return cartService.removeItem(subject(jwt), itemId);
    }

    private UUID subject(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
