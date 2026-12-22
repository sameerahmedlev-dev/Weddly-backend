package com.weddly.payment.service;

import com.weddly.audit.AuditService;
import com.weddly.common.ApiException;
import com.weddly.payment.entity.PaymentTransactionEntity;
import com.weddly.payment.entity.PaymentTransactionEntity.PaymentStatus;
import com.weddly.payment.entity.PaymentTransactionEntity.Provider;
import com.weddly.payment.repository.PaymentTransactionRepository;
import com.weddly.pool.entity.GiftContributionEntity;
import com.weddly.pool.repository.GiftContributionRepository;
import com.weddly.pool.service.PoolService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentTransactionRepository paymentRepository;
    private final GiftContributionRepository contributionRepository;
    private final PoolService poolService;
    private final AuditService auditService;
    private final String webhookSecret;

    public PaymentService(
            PaymentTransactionRepository paymentRepository,
            GiftContributionRepository contributionRepository,
            PoolService poolService,
            AuditService auditService,
            @Value("${weddly.payments.razorpay-webhook-secret}") String webhookSecret
    ) {
        this.paymentRepository = paymentRepository;
        this.contributionRepository = contributionRepository;
        this.poolService = poolService;
        this.auditService = auditService;
        this.webhookSecret = webhookSecret;
    }

    @Transactional
    public PaymentTransactionEntity createOrder(
            UUID userId,
            UUID contributionId,
            Provider provider,
            String idempotencyKey
    ) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = paymentRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        GiftContributionEntity contribution = contributionRepository.findById(contributionId)
                .orElseThrow(() -> ApiException.notFound("Contribution not found."));
        if (!contribution.getContributorUserId().equals(userId)) {
            throw ApiException.forbidden("You can only pay for your own contribution.");
        }

        PaymentTransactionEntity tx = new PaymentTransactionEntity();
        tx.setContributionId(contribution.getId());
        tx.setUserId(userId);
        tx.setProvider(provider != null ? provider : Provider.UPI_MANUAL);
        tx.setProviderOrderId("order_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        tx.setAmount(contribution.getAmount());
        tx.setStatus(PaymentStatus.CREATED);
        tx.setIdempotencyKey(idempotencyKey);
        return paymentRepository.save(tx);
    }

    @Transactional
    public PaymentTransactionEntity verifySignature(
            UUID userId,
            String orderId,
            String paymentId,
            String signature
    ) {
        PaymentTransactionEntity tx = paymentRepository.findByProviderOrderId(orderId)
                .orElseThrow(() -> ApiException.notFound("Payment order not found."));
        if (!tx.getUserId().equals(userId)) {
            throw ApiException.forbidden("Unauthorized payment verification attempt.");
        }
        if (tx.getStatus() == PaymentStatus.VERIFIED) {
            return tx;
        }

        String expected = hmacSha256(orderId + "|" + paymentId, webhookSecret);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            tx.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(tx);
            throw ApiException.badRequest("INVALID_SIGNATURE", "Payment signature verification failed.");
        }

        tx.setProviderPaymentId(paymentId);
        tx.setProviderSignature(signature);
        tx.setStatus(PaymentStatus.VERIFIED);
        tx.setVerifiedAt(Instant.now());
        tx = paymentRepository.save(tx);

        poolService.applyVerifiedContribution(tx.getContributionId());
        auditService.record(userId, null, "PAYMENT_VERIFIED", "PAYMENT", tx.getId(), orderId);
        return tx;
    }

    @Transactional
    public void handleWebhook(String webhookEventId, String orderId, String paymentId, String signatureHeader, String rawPayload) {
        if (webhookEventId != null && paymentRepository.findByWebhookEventId(webhookEventId).isPresent()) {
            return; // Idempotent webhook handling
        }
        String expected = hmacSha256(rawPayload, webhookSecret);
        if (signatureHeader == null || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8)
        )) {
            throw ApiException.unauthorized("Invalid webhook signature.");
        }

        PaymentTransactionEntity tx = paymentRepository.findByProviderOrderId(orderId)
                .orElseThrow(() -> ApiException.notFound("Order not found for webhook."));
        if (tx.getStatus() != PaymentStatus.VERIFIED) {
            tx.setWebhookEventId(webhookEventId);
            tx.setProviderPaymentId(paymentId);
            tx.setStatus(PaymentStatus.VERIFIED);
            tx.setVerifiedAt(Instant.now());
            paymentRepository.save(tx);
            poolService.applyVerifiedContribution(tx.getContributionId());
        }
    }

    @Transactional(readOnly = true)
    public List<PaymentTransactionEntity> listMyPayments(UUID userId) {
        return paymentRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public static String hmacSha256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }
}
