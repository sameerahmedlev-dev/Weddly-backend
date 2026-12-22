package com.weddly.payment.repository;

import com.weddly.payment.entity.PaymentTransactionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransactionEntity, UUID> {
    Optional<PaymentTransactionEntity> findByIdempotencyKey(String idempotencyKey);
    Optional<PaymentTransactionEntity> findByProviderOrderId(String providerOrderId);
    Optional<PaymentTransactionEntity> findByWebhookEventId(String webhookEventId);
    List<PaymentTransactionEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
