package com.weddly.reservation.repository;

import com.weddly.reservation.entity.GiftReservationEntity;
import com.weddly.reservation.entity.GiftReservationEntity.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GiftReservationRepository extends JpaRepository<GiftReservationEntity, UUID> {
    Optional<GiftReservationEntity> findByIdempotencyKey(String idempotencyKey);
    Optional<GiftReservationEntity> findByGiftIdAndStatus(UUID giftId, ReservationStatus status);
    List<GiftReservationEntity> findByGuestUserIdOrderByCreatedAtDesc(UUID guestUserId);
    List<GiftReservationEntity> findByEventIdOrderByCreatedAtDesc(UUID eventId);
    List<GiftReservationEntity> findByStatusAndExpiresAtBefore(ReservationStatus status, Instant cutoff);
}
