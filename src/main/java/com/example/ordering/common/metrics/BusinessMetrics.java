package com.example.ordering.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class BusinessMetrics {

    private final Counter ordersCreated;
    private final Counter paymentsSuccess;
    private final Counter paymentsFailed;

    public BusinessMetrics(MeterRegistry meterRegistry) {
        ordersCreated = Counter.builder("orders_created_total")
            .description("Orders committed successfully")
            .register(meterRegistry);
        paymentsSuccess = Counter.builder("payments_success_total")
            .description("Verified payments committed successfully")
            .register(meterRegistry);
        paymentsFailed = Counter.builder("payments_failed_total")
            .description("Verified failed payments committed successfully")
            .register(meterRegistry);
    }

    public void orderCreated() {
        incrementAfterCommit(ordersCreated::increment);
    }

    public void paymentSucceeded() {
        incrementAfterCommit(paymentsSuccess::increment);
    }

    public void paymentFailed() {
        incrementAfterCommit(paymentsFailed::increment);
    }

    private void incrementAfterCommit(Runnable increment) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    increment.run();
                }
            });
        } else {
            increment.run();
        }
    }
}
