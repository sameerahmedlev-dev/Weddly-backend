package com.weddly.reservation.controller;

import com.weddly.common.ApiResponse;
import com.weddly.reservation.entity.GiftReservationEntity;
import com.weddly.reservation.service.ReservationService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ReservationController {

    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    public record ReserveRequest(
            Integer expiryHours,
            @Size(max = 500) String note
    ) {}

    @PostMapping("/gifts/{giftId}/reservations")
    public ResponseEntity<ApiResponse<GiftReservationEntity>> reserveGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) ReserveRequest request
    ) {
        Integer hours = request != null ? request.expiryHours() : null;
        String note = request != null ? request.note() : null;
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "Gift reserved",
                        reservationService.reserveGift(user.userId(), giftId, hours, note, idempotencyKey)
                ));
    }

    @GetMapping("/reservations/me")
    public ResponseEntity<ApiResponse<List<GiftReservationEntity>>> myReservations(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(reservationService.listMyReservations(user.userId())));
    }

    @PostMapping("/reservations/{reservationId}/purchase")
    public ResponseEntity<ApiResponse<GiftReservationEntity>> confirmPurchase(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID reservationId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Gift marked as purchased",
                reservationService.confirmPurchase(user.userId(), reservationId)
        ));
    }

    @DeleteMapping("/reservations/{reservationId}")
    public ResponseEntity<ApiResponse<GiftReservationEntity>> cancelReservation(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID reservationId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Reservation cancelled",
                reservationService.cancelReservation(user.userId(), reservationId)
        ));
    }
}
