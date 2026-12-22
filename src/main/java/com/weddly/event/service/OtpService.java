package com.weddly.event.service;

import com.weddly.common.ApiException;
import com.weddly.event.entity.OtpVerificationEntity;
import com.weddly.event.repository.OtpVerificationRepository;
import com.weddly.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);

    private final OtpVerificationRepository otpRepository;
    private final JwtService jwtService;
    private final SecureRandom secureRandom = new SecureRandom();

    public OtpService(OtpVerificationRepository otpRepository, JwtService jwtService) {
        this.otpRepository = otpRepository;
        this.jwtService = jwtService;
    }

    /**
     * Generates a cryptographically random 6-digit OTP, stores its salted SHA-256 hash,
     * and dispatches delivery asynchronously. Returns the generated code only to internal
     * dispatchers/tests (never exposed in REST responses).
     */
    @Transactional
    public String createAndDispatchOtp(UUID eventId, String normalizedPhone, String idempotencyKey) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = otpRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return "";
            }
        }

        int codeInt = 100_000 + secureRandom.nextInt(900_000);
        String rawOtp = Integer.toString(codeInt);

        OtpVerificationEntity entity = new OtpVerificationEntity();
        entity.setEventId(eventId);
        entity.setPhone(normalizedPhone);
        entity.setOtpHash(hashOtp(rawOtp, normalizedPhone));
        entity.setExpiresAt(Instant.now().plus(5, ChronoUnit.MINUTES));
        entity.setIdempotencyKey(idempotencyKey);
        otpRepository.save(entity);

        dispatchAsync(normalizedPhone, rawOtp);
        return rawOtp;
    }

    @Async
    protected void dispatchAsync(String phone, String rawOtp) {
        // Hook for SMS gateway (e.g., Twilio/MSG91/SNS). Never log OTPs in production logs.
        log.debug("Queued OTP dispatch for event guest phone ending in {}",
                phone.length() >= 4 ? phone.substring(phone.length() - 4) : "****");
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void verifyOtp(UUID eventId, String normalizedPhone, String submittedOtp) {
        OtpVerificationEntity latest = otpRepository
                .findTopByEventIdAndPhoneOrderByCreatedAtDesc(eventId, normalizedPhone)
                .orElseThrow(() -> ApiException.badRequest("OTP_NOT_FOUND", "Please request an OTP first."));

        if (latest.getVerifiedAt() != null) {
            throw ApiException.badRequest("OTP_ALREADY_USED", "This OTP has already been used. Please request a new one.");
        }
        if (latest.isExpired()) {
            throw ApiException.badRequest("OTP_EXPIRED", "OTP has expired. Please request a new one.");
        }
        if (latest.isLocked()) {
            throw ApiException.badRequest("OTP_LOCKED", "Too many failed OTP attempts. Please request a new OTP.");
        }

        String submittedHash = hashOtp(submittedOtp.trim(), normalizedPhone);
        boolean matches = MessageDigest.isEqual(
                latest.getOtpHash().getBytes(StandardCharsets.UTF_8),
                submittedHash.getBytes(StandardCharsets.UTF_8)
        );

        if (!matches) {
            latest.setAttempts(latest.getAttempts() + 1);
            otpRepository.save(latest);
            throw ApiException.badRequest("INVALID_OTP", "Invalid verification code.");
        }

        latest.setVerifiedAt(Instant.now());
        otpRepository.save(latest);
    }

    private String hashOtp(String otp, String phone) {
        return jwtService.sha256(otp + ":" + phone);
    }
}
