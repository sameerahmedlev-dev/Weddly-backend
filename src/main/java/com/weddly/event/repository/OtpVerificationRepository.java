package com.weddly.event.repository;

import com.weddly.event.entity.OtpVerificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface OtpVerificationRepository extends JpaRepository<OtpVerificationEntity, UUID> {
    Optional<OtpVerificationEntity> findByIdempotencyKey(String idempotencyKey);
    Optional<OtpVerificationEntity> findTopByEventIdAndPhoneOrderByCreatedAtDesc(UUID eventId, String phone);
}
