package com.example.ordering.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ErrorResponse> handleNotFound(
        ResourceNotFoundException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    ResponseEntity<ErrorResponse> handleDuplicate(
        DuplicateResourceException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> handleDatabaseConflict(
        DataIntegrityViolationException exception,
        HttpServletRequest request
    ) {
        log.warn("Database constraint rejected request on {}", request.getRequestURI());
        return error(
            HttpStatus.CONFLICT,
            "DUPLICATE_RESOURCE",
            "The requested resource conflicts with existing data",
            request
        );
    }

    @ExceptionHandler(DomainAuthenticationException.class)
    ResponseEntity<ErrorResponse> handleAuthentication(
        DomainAuthenticationException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.UNAUTHORIZED, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(CartOperationException.class)
    ResponseEntity<ErrorResponse> handleCartOperation(
        CartOperationException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(InvalidOrderStateException.class)
    ResponseEntity<ErrorResponse> handleInvalidOrderState(
        InvalidOrderStateException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(InsufficientInventoryException.class)
    ResponseEntity<ErrorResponse> handleInsufficientInventory(
        InsufficientInventoryException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(InventoryConflictException.class)
    ResponseEntity<ErrorResponse> handleInventoryConflict(
        InventoryConflictException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(InvalidPaymentStateException.class)
    ResponseEntity<ErrorResponse> handleInvalidPaymentState(
        InvalidPaymentStateException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(PaymentGatewayException.class)
    ResponseEntity<ErrorResponse> handlePaymentGateway(
        PaymentGatewayException exception,
        HttpServletRequest request
    ) {
        log.warn("Payment gateway operation failed on {}: {}", request.getRequestURI(), exception.getCode());
        return error(HttpStatus.BAD_GATEWAY, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(PaymentWebhookException.class)
    ResponseEntity<ErrorResponse> handlePaymentWebhook(
        PaymentWebhookException exception,
        HttpServletRequest request
    ) {
        HttpStatus status = "INVALID_WEBHOOK_SIGNATURE".equals(exception.getCode())
            ? HttpStatus.UNAUTHORIZED
            : HttpStatus.BAD_REQUEST;
        return error(status, exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> handleOptimisticLockingConflict(
        OptimisticLockingFailureException exception,
        HttpServletRequest request
    ) {
        log.warn("Concurrent inventory update rejected on {}", request.getRequestURI());
        return error(
            HttpStatus.CONFLICT,
            "INVENTORY_CONFLICT",
            "Inventory changed concurrently; refresh and try again",
            request
        );
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class})
    ResponseEntity<ErrorResponse> handleValidation(Exception exception, HttpServletRequest request) {
        String message = exception instanceof MethodArgumentNotValidException methodArgumentNotValid
            ? methodArgumentNotValid.getBindingResult().getAllErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage() == null ? "Request validation failed" : error.getDefaultMessage())
                .orElse("Request validation failed")
            : exception.getMessage();
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(
        MethodArgumentTypeMismatchException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.BAD_REQUEST,
            "INVALID_REQUEST",
            "Invalid value for parameter '" + exception.getName() + "'",
            request
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadableMessage(
        HttpMessageNotReadableException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Request body is invalid", request);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<ErrorResponse> handleNotAcceptable(
        HttpMediaTypeNotAcceptableException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.NOT_ACCEPTABLE,
            "NOT_ACCEPTABLE",
            "The requested response media type is not supported",
            request
        );
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        log.error("Unexpected request failure on {}", request.getRequestURI(), exception);
        return error(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "INTERNAL_ERROR",
            "An unexpected error occurred",
            request
        );
    }

    private ResponseEntity<ErrorResponse> error(
        HttpStatus status,
        String code,
        String message,
        HttpServletRequest request
    ) {
        return ResponseEntity.status(status).body(new ErrorResponse(
            OffsetDateTime.now(ZoneOffset.UTC),
            status.value(),
            code,
            message,
            request.getRequestURI()
        ));
    }
}
