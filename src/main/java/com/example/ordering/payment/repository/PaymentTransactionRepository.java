package com.example.ordering.payment.repository;

import com.example.ordering.payment.domain.PaymentTransaction;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    Optional<PaymentTransaction> findByProviderEventId(String providerEventId);

    long countByPaymentId(Long paymentId);
}
