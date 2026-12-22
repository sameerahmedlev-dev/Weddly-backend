package com.weddly.pool.controller;

import com.weddly.common.ApiResponse;
import com.weddly.pool.dto.PoolDtos.OrganizerPoolResponse;
import com.weddly.pool.entity.GiftContributionEntity;
import com.weddly.pool.entity.GiftPoolEntity;
import com.weddly.pool.entity.GiftPoolEntity.FinancialPrivacyMode;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import com.weddly.pool.entity.PoolRefundEntity;
import com.weddly.pool.entity.PoolRefundEntity.RefundStatus;
import com.weddly.pool.service.PoolService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class PoolController {

    private final PoolService poolService;

    public PoolController(PoolService poolService) {
        this.poolService = poolService;
    }

    public record CreatePoolRequest(
            @Size(max = 200) String title,
            @Size(max = 2000) String description,
            @DecimalMin("1.00") BigDecimal targetAmount,
            SplitMode splitMode,
            @Min(1) int plannedParticipants,
            Instant deadline,
            FinancialPrivacyMode financialPrivacyMode
    ) {}

    public record ContributeRequest(
            @NotNull @DecimalMin("1.00") BigDecimal amount,
            SplitMode splitType,
            boolean anonymous,
            @Size(max = 500) String message
    ) {}

    public record UpdatePrivacyRequest(@NotNull FinancialPrivacyMode financialPrivacyMode) {}
    public record ExtendDeadlineRequest(@NotNull Instant newDeadline) {}
    public record AlternativeGiftRequest(@NotNull UUID alternativeGiftId) {}
    public record ConsentRequest(@NotNull Boolean consent) {}
    public record UpdateRefundRequest(@NotNull RefundStatus status, String providerRefundId, String failureReason) {}

    @GetMapping("/events/{eventId}/pools")
    public ResponseEntity<ApiResponse<List<Object>>> listPools(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(poolService.listPoolViewsForEvent(user.userId(), eventId)));
    }

    @PostMapping("/gifts/{giftId}/pools")
    public ResponseEntity<ApiResponse<GiftPoolEntity>> createPool(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreatePoolRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "Group pool created",
                        poolService.createPool(
                                user.userId(), giftId, request.title(), request.description(),
                                request.targetAmount(), request.splitMode(), request.plannedParticipants(),
                                request.deadline(), request.financialPrivacyMode(), idempotencyKey
                        )
                ));
    }

    @PatchMapping("/pools/{poolId}/privacy")
    public ResponseEntity<ApiResponse<OrganizerPoolResponse>> updatePrivacy(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId,
            @Valid @RequestBody UpdatePrivacyRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Privacy settings updated",
                poolService.updatePrivacyMode(user.userId(), poolId, request.financialPrivacyMode())
        ));
    }

    @PostMapping("/pools/{poolId}/complete-remaining")
    public ResponseEntity<ApiResponse<OrganizerPoolResponse>> completeRemaining(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Remaining balance completed by organizer",
                poolService.completeRemainingAmount(user.userId(), poolId, idempotencyKey)
        ));
    }

    @PostMapping("/pools/{poolId}/extend-deadline")
    public ResponseEntity<ApiResponse<OrganizerPoolResponse>> extendDeadline(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId,
            @Valid @RequestBody ExtendDeadlineRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Pool deadline extended",
                poolService.extendDeadline(user.userId(), poolId, request.newDeadline())
        ));
    }

    @PostMapping("/pools/{poolId}/alternative-gift")
    public ResponseEntity<ApiResponse<OrganizerPoolResponse>> selectAlternativeGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId,
            @Valid @RequestBody AlternativeGiftRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Alternative gift proposed to contributors",
                poolService.selectAlternativeGift(user.userId(), poolId, request.alternativeGiftId())
        ));
    }

    @PostMapping("/contributions/{contributionId}/consent")
    public ResponseEntity<ApiResponse<GiftContributionEntity>> respondConsent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID contributionId,
            @Valid @RequestBody ConsentRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Consent recorded",
                poolService.respondToReallocationConsent(user.userId(), contributionId, request.consent())
        ));
    }

    @PostMapping("/pools/{poolId}/cancel-and-refund")
    public ResponseEntity<ApiResponse<OrganizerPoolResponse>> cancelAndRefund(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Pool cancellation & refund tracking initiated",
                poolService.cancelAndInitiateRefunds(user.userId(), poolId)
        ));
    }

    @GetMapping("/pools/{poolId}/refunds")
    public ResponseEntity<ApiResponse<List<PoolRefundEntity>>> listRefunds(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(poolService.listRefundsForPool(user.userId(), poolId)));
    }

    @PatchMapping("/refunds/{refundId}")
    public ResponseEntity<ApiResponse<PoolRefundEntity>> updateRefund(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID refundId,
            @Valid @RequestBody UpdateRefundRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Refund status updated",
                poolService.updateRefundStatus(
                        user.userId(), refundId, request.status(), request.providerRefundId(), request.failureReason()
                )
        ));
    }

    @GetMapping("/pools/{poolId}/contributions")
    public ResponseEntity<ApiResponse<List<Object>>> listContributions(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(poolService.listContributionViewsForPool(user.userId(), poolId)));
    }

    @PostMapping("/pools/{poolId}/contributions")
    public ResponseEntity<ApiResponse<GiftContributionEntity>> contribute(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ContributeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "Contribution recorded as Pending Verification",
                        poolService.createContributionPledge(
                                user.userId(), poolId, request.amount(), request.splitType(),
                                request.anonymous(), request.message(), idempotencyKey
                        )
                ));
    }

    @PostMapping("/pools/{poolId}/purchase")
    public ResponseEntity<ApiResponse<GiftPoolEntity>> markPurchased(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Pool completed", poolService.markPoolPurchased(user.userId(), poolId)));
    }

    @DeleteMapping("/pools/{poolId}")
    public ResponseEntity<ApiResponse<GiftPoolEntity>> cancelPool(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID poolId
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Pool cancelled", poolService.cancelPool(user.userId(), poolId)));
    }

    @GetMapping("/contributions/me")
    public ResponseEntity<ApiResponse<List<GiftContributionEntity>>> myContributions(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(poolService.listMyContributions(user.userId())));
    }
}
