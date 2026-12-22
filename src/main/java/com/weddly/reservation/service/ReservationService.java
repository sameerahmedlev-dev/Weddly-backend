package com.weddly.reservation.service;

import com.weddly.audit.AuditService;
import com.weddly.auth.entity.UserEntity;
import com.weddly.auth.repository.UserRepository;
import com.weddly.common.ApiException;
import com.weddly.event.entity.WeddingEventEntity;
import com.weddly.event.service.EventService;
import com.weddly.gift.entity.GiftEntity;
import com.weddly.gift.entity.GiftEnums.*;
import com.weddly.gift.repository.GiftRepository;
import com.weddly.notification.service.NotificationService;
import com.weddly.reservation.entity.GiftReservationEntity;
import com.weddly.reservation.entity.GiftReservationEntity.ReservationStatus;
import com.weddly.reservation.repository.GiftReservationRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class ReservationService {

    private final GiftRepository giftRepository;
    private final GiftReservationRepository reservationRepository;
    private final UserRepository userRepository;
    private final EventService eventService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public ReservationService(
            GiftRepository giftRepository,
            GiftReservationRepository reservationRepository,
            UserRepository userRepository,
            EventService eventService,
            NotificationService notificationService,
            AuditService auditService
    ) {
        this.giftRepository = giftRepository;
        this.reservationRepository = reservationRepository;
        this.userRepository = userRepository;
        this.eventService = eventService;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    @Transactional
    public GiftReservationEntity reserveGift(
            UUID userId,
            UUID giftId,
            Integer expiryHoursOverride,
            String note,
            String idempotencyKey
    ) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = reservationRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        GiftEntity gift = giftRepository.findByIdForUpdate(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        WeddingEventEntity event = eventService.requireMemberAccess(gift.getEventId(), userId);

        if (gift.getStatus() != GiftStatus.AVAILABLE) {
            throw ApiException.conflict(
                    "GIFT_NOT_AVAILABLE",
                    "This gift is currently " + gift.getStatus() + " and cannot be reserved."
            );
        }

        UserEntity guest = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        int hours = (expiryHoursOverride != null && (expiryHoursOverride == 24 || expiryHoursOverride == 48))
                ? expiryHoursOverride
                : event.getReservationExpiryHours();

        GiftReservationEntity reservation = new GiftReservationEntity();
        reservation.setGiftId(gift.getId());
        reservation.setEventId(event.getId());
        reservation.setGuestUserId(userId);
        reservation.setGuestName(guest.getFullName());
        reservation.setGuestEmail(guest.getEmail());
        reservation.setQuantity(gift.getQuantityNeeded());
        reservation.setStatus(ReservationStatus.ACTIVE);
        reservation.setExpiryHours(hours);
        reservation.setExpiresAt(Instant.now().plus(hours, ChronoUnit.HOURS));
        reservation.setNote(note);
        reservation.setIdempotencyKey(idempotencyKey);
        reservation = reservationRepository.save(reservation);

        gift.setStatus(GiftStatus.RESERVED);
        gift.setGiftingMethod(GiftingMethod.INDIVIDUAL_RESERVATION);
        giftRepository.save(gift);

        auditService.record(userId, event.getId(), "GIFT_RESERVED", "GIFT_RESERVATION", reservation.getId(), gift.getTitle());
        notificationService.sendDeduplicated(
                event.getOwnerUserId(),
                event.getId(),
                "Gift Reserved",
                guest.getFullName() + " reserved " + gift.getTitle() + " (" + hours + "h hold).",
                "RESERVATION",
                "/gifts/" + gift.getId(),
                "res-created-" + reservation.getId()
        );
        return reservation;
    }

    @Transactional
    public GiftReservationEntity confirmPurchase(UUID userId, UUID reservationId) {
        GiftReservationEntity reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> ApiException.notFound("Reservation not found."));
        GiftEntity gift = giftRepository.findByIdForUpdate(reservation.getGiftId())
                .orElseThrow(() -> ApiException.notFound("Gift not found."));

        boolean isAdmin = eventService.isEventAdmin(
                eventService.requireMemberAccess(gift.getEventId(), userId), userId
        );
        if (!reservation.getGuestUserId().equals(userId) && !isAdmin) {
            throw ApiException.forbidden("Only the reserving guest or couple can confirm purchase.");
        }
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw ApiException.conflict("INVALID_STATE", "Only active reservations can be marked purchased.");
        }

        reservation.setStatus(ReservationStatus.PURCHASED);
        reservation.setPurchasedAt(Instant.now());
        reservation = reservationRepository.save(reservation);

        gift.setStatus(GiftStatus.PURCHASED);
        giftRepository.save(gift);

        auditService.record(userId, gift.getEventId(), "GIFT_PURCHASED", "GIFT_RESERVATION", reservation.getId(), gift.getTitle());
        return reservation;
    }

    @Transactional
    public GiftReservationEntity cancelReservation(UUID userId, UUID reservationId) {
        GiftReservationEntity reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> ApiException.notFound("Reservation not found."));
        GiftEntity gift = giftRepository.findByIdForUpdate(reservation.getGiftId())
                .orElseThrow(() -> ApiException.notFound("Gift not found."));

        boolean isAdmin = eventService.isEventAdmin(
                eventService.requireMemberAccess(gift.getEventId(), userId), userId
        );
        if (!reservation.getGuestUserId().equals(userId) && !isAdmin) {
            throw ApiException.forbidden("You cannot cancel another guest's reservation.");
        }
        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw ApiException.conflict("INVALID_STATE", "Reservation is no longer active.");
        }

        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setCancelledAt(Instant.now());
        reservation = reservationRepository.save(reservation);

        gift.setStatus(GiftStatus.AVAILABLE);
        gift.setGiftingMethod(GiftingMethod.NONE);
        giftRepository.save(gift);

        auditService.record(userId, gift.getEventId(), "RESERVATION_CANCELLED", "GIFT_RESERVATION", reservation.getId(), gift.getTitle());
        return reservation;
    }

    @Transactional(readOnly = true)
    public List<GiftReservationEntity> listMyReservations(UUID userId) {
        return reservationRepository.findByGuestUserIdOrderByCreatedAtDesc(userId);
    }

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void expireOverdueReservations() {
        List<GiftReservationEntity> overdue =
                reservationRepository.findByStatusAndExpiresAtBefore(ReservationStatus.ACTIVE, Instant.now());
        for (GiftReservationEntity reservation : overdue) {
            reservation.setStatus(ReservationStatus.EXPIRED);
            reservationRepository.save(reservation);

            giftRepository.findByIdForUpdate(reservation.getGiftId()).ifPresent(gift -> {
                if (gift.getStatus() == GiftStatus.RESERVED) {
                    gift.setStatus(GiftStatus.AVAILABLE);
                    gift.setGiftingMethod(GiftingMethod.NONE);
                    giftRepository.save(gift);
                }
            });

            notificationService.sendDeduplicated(
                    reservation.getGuestUserId(),
                    reservation.getEventId(),
                    "Reservation Expired",
                    "Your reservation for " + reservation.getGuestName() + " expired and the gift is Available again.",
                    "RESERVATION_EXPIRED",
                    "/gifts/" + reservation.getGiftId(),
                    "res-expired-" + reservation.getId()
            );
        }
    }
}
