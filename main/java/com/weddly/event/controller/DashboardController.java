package com.weddly.event.controller;

import com.weddly.common.ApiResponse;
import com.weddly.event.service.EventService;
import com.weddly.gift.entity.GiftEntity;
import com.weddly.gift.entity.GiftEnums.GiftStatus;
import com.weddly.gift.repository.GiftRepository;
import com.weddly.pool.entity.GiftPoolEntity;
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import com.weddly.pool.repository.GiftPoolRepository;
import com.weddly.reservation.entity.GiftReservationEntity;
import com.weddly.reservation.repository.GiftReservationRepository;
import com.weddly.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/events/{eventId}/dashboard")
public class DashboardController {

    private final EventService eventService;
    private final GiftRepository giftRepository;
    private final GiftPoolRepository poolRepository;
    private final GiftReservationRepository reservationRepository;

    public DashboardController(
            EventService eventService,
            GiftRepository giftRepository,
            GiftPoolRepository poolRepository,
            GiftReservationRepository reservationRepository
    ) {
        this.eventService = eventService;
        this.giftRepository = giftRepository;
        this.poolRepository = poolRepository;
        this.reservationRepository = reservationRepository;
    }

    public record DashboardResponse(
            long totalGifts,
            long availableGifts,
            long reservedGifts,
            long openPools,
            long fullyFundedGifts,
            long purchasedGifts,
            BigDecimal totalContributionAmount,
            List<GiftReservationEntity> recentReservations
    ) {}

    @GetMapping
    public ResponseEntity<ApiResponse<DashboardResponse>> getDashboard(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId
    ) {
        eventService.requireAdminAccess(eventId, user.userId());

        List<GiftEntity> gifts = giftRepository.findByEventIdAndDeletedAtIsNull(eventId);
        List<GiftPoolEntity> pools = poolRepository.findByEventIdAndStatusNotOrderByCreatedAtDesc(
                eventId, PoolStatus.CANCELLED
        );
        List<GiftReservationEntity> reservations = reservationRepository.findByEventIdOrderByCreatedAtDesc(eventId);

        BigDecimal totalCollected = pools.stream()
                .map(GiftPoolEntity::getCollectedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        DashboardResponse dto = new DashboardResponse(
                gifts.size(),
                gifts.stream().filter(g -> g.getStatus() == GiftStatus.AVAILABLE).count(),
                gifts.stream().filter(g -> g.getStatus() == GiftStatus.RESERVED).count(),
                pools.stream().filter(p -> p.getStatus() == PoolStatus.OPEN).count(),
                gifts.stream().filter(g -> g.getStatus() == GiftStatus.FULLY_FUNDED).count(),
                gifts.stream().filter(g -> g.getStatus() == GiftStatus.PURCHASED).count(),
                totalCollected,
                reservations.stream().limit(10).toList()
        );

        return ResponseEntity.ok(ApiResponse.ok(dto));
    }
}
