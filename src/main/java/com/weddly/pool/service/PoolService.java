package com.weddly.pool.service;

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
import com.weddly.pool.dto.PoolDtos.*;
import com.weddly.pool.entity.GiftContributionEntity;
import com.weddly.pool.entity.GiftContributionEntity.ContributionStatus;
import com.weddly.pool.entity.GiftContributionEntity.ReallocationConsentStatus;
import com.weddly.pool.entity.GiftPoolEntity;
import com.weddly.pool.entity.GiftPoolEntity.FinancialPrivacyMode;
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import com.weddly.pool.entity.PoolRefundEntity;
import com.weddly.pool.entity.PoolRefundEntity.RefundStatus;
import com.weddly.pool.repository.GiftContributionRepository;
import com.weddly.pool.repository.GiftPoolRepository;
import com.weddly.pool.repository.PoolRefundRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class PoolService {

    private static final List<PoolStatus> CONTRIBUTION_OPEN_STATUSES =
            List.of(PoolStatus.OPEN, PoolStatus.DEADLINE_EXTENDED);

    private final GiftRepository giftRepository;
    private final GiftPoolRepository poolRepository;
    private final GiftContributionRepository contributionRepository;
    private final PoolRefundRepository refundRepository;
    private final UserRepository userRepository;
    private final EventService eventService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public PoolService(
            GiftRepository giftRepository,
            GiftPoolRepository poolRepository,
            GiftContributionRepository contributionRepository,
            PoolRefundRepository refundRepository,
            UserRepository userRepository,
            EventService eventService,
            NotificationService notificationService,
            AuditService auditService
    ) {
        this.giftRepository = giftRepository;
        this.poolRepository = poolRepository;
        this.contributionRepository = contributionRepository;
        this.refundRepository = refundRepository;
        this.userRepository = userRepository;
        this.eventService = eventService;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<GiftPoolEntity> listPoolsForEvent(UUID userId, UUID eventId) {
        eventService.requireMemberAccess(eventId, userId);
        return poolRepository.findByEventIdAndStatusNotOrderByCreatedAtDesc(eventId, PoolStatus.CANCELLED);
    }

    @Transactional(readOnly = true)
    public List<Object> listPoolViewsForEvent(UUID userId, UUID eventId) {
        WeddingEventEntity event = eventService.requireMemberAccess(eventId, userId);
        boolean isAdmin = eventService.isEventAdmin(event, userId);
        List<GiftPoolEntity> pools =
                poolRepository.findByEventIdAndStatusNotOrderByCreatedAtDesc(eventId, PoolStatus.CANCELLED);

        return pools.stream()
                .map(pool -> {
                    int contributorCount = activeContributorCount(pool.getId());
                    return isAdmin
                            ? (Object) toOrganizerResponse(pool, contributorCount)
                            : (Object) toGuestResponse(pool, contributorCount);
                })
                .toList();
    }

    @Transactional
    public GiftPoolEntity createPool(
            UUID userId,
            UUID giftId,
            String title,
            String description,
            BigDecimal targetAmount,
            SplitMode splitMode,
            int plannedParticipants,
            Instant deadline,
            String idempotencyKey
    ) {
        return createPool(
                userId, giftId, title, description, targetAmount,
                splitMode, plannedParticipants, deadline, FinancialPrivacyMode.HIDE_ALL, idempotencyKey
        );
    }

    @Transactional
    public GiftPoolEntity createPool(
            UUID userId,
            UUID giftId,
            String title,
            String description,
            BigDecimal targetAmount,
            SplitMode splitMode,
            int plannedParticipants,
            Instant deadline,
            FinancialPrivacyMode privacyMode,
            String idempotencyKey
    ) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = poolRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        GiftEntity gift = giftRepository.findByIdForUpdate(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        WeddingEventEntity event = eventService.requireMemberAccess(gift.getEventId(), userId);

        if (gift.getStatus() != GiftStatus.AVAILABLE) {
            throw ApiException.conflict(
                    "GIFT_NOT_AVAILABLE",
                    "Cannot create a group pool because this gift is currently " + gift.getStatus() + "."
            );
        }

        UserEntity organizer = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        GiftPoolEntity pool = new GiftPoolEntity();
        pool.setGiftId(gift.getId());
        pool.setEventId(event.getId());
        pool.setOrganizerUserId(userId);
        pool.setOrganizerName(organizer.getFullName());
        pool.setTitle(title != null && !title.isBlank() ? title.trim() : gift.getTitle() + " Group Pool");
        pool.setDescription(description);
        pool.setTargetAmount(targetAmount != null ? targetAmount : gift.getPrice());
        pool.setSplitMode(splitMode != null ? splitMode : SplitMode.CUSTOM);
        pool.setPlannedParticipants(Math.max(1, plannedParticipants));
        pool.setDeadline(deadline != null ? deadline : event.getEventDate());
        pool.setStatus(PoolStatus.OPEN);
        pool.setFinancialPrivacyMode(privacyMode != null ? privacyMode : FinancialPrivacyMode.HIDE_ALL);
        pool.setIdempotencyKey(idempotencyKey);
        pool = poolRepository.save(pool);

        gift.setStatus(GiftStatus.POOL_OPEN);
        gift.setGiftingMethod(GiftingMethod.GROUP_POOL);
        giftRepository.save(gift);

        auditService.record(userId, event.getId(), "POOL_CREATED", "GIFT_POOL", pool.getId(), pool.getTitle());
        notificationService.sendDeduplicated(
                event.getOwnerUserId(),
                event.getId(),
                "Group Pool Created",
                organizer.getFullName() + " started a group pool for " + gift.getTitle() + ".",
                "POOL_CREATED",
                "/pools/" + pool.getId(),
                "pool-created-" + pool.getId()
        );
        return pool;
    }

    @Transactional
    public OrganizerPoolResponse updatePrivacyMode(UUID userId, UUID poolId, FinancialPrivacyMode mode) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        pool.setFinancialPrivacyMode(mode);
        pool = poolRepository.save(pool);
        auditService.record(userId, pool.getEventId(), "POOL_PRIVACY_UPDATED", "GIFT_POOL", poolId, mode.name());
        return toOrganizerResponse(pool, activeContributorCount(poolId));
    }

    @Transactional
    public GiftContributionEntity createContributionPledge(
            UUID userId,
            UUID poolId,
            BigDecimal amount,
            SplitMode splitType,
            boolean anonymous,
            String message,
            String idempotencyKey
    ) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = contributionRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) return existing.get();
        }

        GiftPoolEntity pool = poolRepository.findByIdForUpdate(poolId)
                .orElseThrow(() -> ApiException.notFound("Group pool not found."));
        eventService.requireMemberAccess(pool.getEventId(), userId);

        if (!CONTRIBUTION_OPEN_STATUSES.contains(pool.getStatus())) {
            throw ApiException.conflict(
                    "POOL_CLOSED",
                    "This group pool is " + pool.getStatus() + " and not accepting contributions."
            );
        }
        if (Instant.now().isAfter(pool.getDeadline())) {
            throw ApiException.conflict(
                    "DEADLINE_PASSED",
                    "The contribution deadline has passed for this group pool."
            );
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Contribution amount must be positive.");
        }
        BigDecimal remaining = pool.getTargetAmount().subtract(pool.getCollectedAmount());
        if (amount.compareTo(remaining) > 0) {
            throw ApiException.badRequest(
                    "EXCEEDS_TARGET",
                    "Contribution exceeds the remaining gift pool limit."
            );
        }

        UserEntity contributor = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        GiftContributionEntity contribution = new GiftContributionEntity();
        contribution.setPoolId(pool.getId());
        contribution.setEventId(pool.getEventId());
        contribution.setContributorUserId(userId);
        contribution.setContributorName(contributor.getFullName());
        contribution.setContributorEmail(contributor.getEmail());
        contribution.setAmount(amount);
        contribution.setSplitType(splitType != null ? splitType : pool.getSplitMode());
        contribution.setAnonymous(anonymous);
        contribution.setStatus(ContributionStatus.PENDING_VERIFICATION);
        contribution.setMessage(message);
        contribution.setIdempotencyKey(idempotencyKey);
        return contributionRepository.save(contribution);
    }

    @Transactional
    public void applyVerifiedContribution(UUID contributionId) {
        GiftContributionEntity contribution = contributionRepository.findById(contributionId)
                .orElseThrow(() -> ApiException.notFound("Contribution not found."));
        if (contribution.getStatus() == ContributionStatus.VERIFIED) return;

        GiftPoolEntity pool = poolRepository.findByIdForUpdate(contribution.getPoolId())
                .orElseThrow(() -> ApiException.notFound("Pool not found."));

        contribution.setStatus(ContributionStatus.VERIFIED);
        contributionRepository.save(contribution);

        BigDecimal newCollected = pool.getCollectedAmount().add(contribution.getAmount());
        pool.setCollectedAmount(newCollected);

        if (newCollected.compareTo(pool.getTargetAmount()) >= 0) {
            pool.setStatus(PoolStatus.FULLY_FUNDED);
            giftRepository.findByIdForUpdate(pool.getGiftId()).ifPresent(gift -> {
                gift.setStatus(GiftStatus.FULLY_FUNDED);
                giftRepository.save(gift);
            });
            notificationService.sendDeduplicated(
                    pool.getOrganizerUserId(),
                    pool.getEventId(),
                    "Pool Fully Funded!",
                    pool.getTitle() + " is now fully funded and ready for purchase.",
                    "POOL_FUNDED",
                    "/pools/" + pool.getId(),
                    "pool-funded-" + pool.getId()
            );
        }
        poolRepository.save(pool);
    }

    // --- Scheduled Deadline Reminders & Incomplete Pool Transitions ---

    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void processPoolDeadlinesAndReminders() {
        Instant now = Instant.now();

        // 1. Send 24-hour reminder notifications (non-financial)
        List<GiftPoolEntity> upcoming = poolRepository.findByStatusInAndDeadlineBetween(
                CONTRIBUTION_OPEN_STATUSES, now, now.plus(24, ChronoUnit.HOURS)
        );
        for (GiftPoolEntity pool : upcoming) {
            notificationService.sendDeduplicated(
                    pool.getOrganizerUserId(),
                    pool.getEventId(),
                    "Pool Deadline Approaching",
                    pool.getTitle() + " closes within 24 hours.",
                    "POOL_REMINDER",
                    "/pools/" + pool.getId(),
                    "pool-reminder-" + pool.getId()
            );
        }

        // 2. Transition expired incomplete pools to FUNDING_INCOMPLETE
        List<GiftPoolEntity> expired = poolRepository.findByStatusInAndDeadlineBefore(
                CONTRIBUTION_OPEN_STATUSES, now
        );
        for (GiftPoolEntity pool : expired) {
            if (pool.getCollectedAmount().compareTo(pool.getTargetAmount()) < 0) {
                pool.setStatus(PoolStatus.FUNDING_INCOMPLETE);
                poolRepository.save(pool);

                WeddingEventEntity event = eventService.requireMemberAccess(pool.getEventId(), pool.getOrganizerUserId());
                notificationService.sendDeduplicated(
                        event.getOwnerUserId(),
                        pool.getEventId(),
                        "Group Pool Funding Incomplete",
                        pool.getTitle() + " reached its deadline without hitting the target. Choose a next step.",
                        "POOL_INCOMPLETE",
                        "/pools/" + pool.getId(),
                        "pool-incomplete-couple-" + pool.getId()
                );

                List<GiftContributionEntity> contributors =
                        contributionRepository.findByPoolIdOrderByCreatedAtDesc(pool.getId());
                for (GiftContributionEntity c : contributors) {
                    if (c.getStatus() == ContributionStatus.VERIFIED
                            || c.getStatus() == ContributionStatus.PENDING_VERIFICATION) {
                        notificationService.sendDeduplicated(
                                c.getContributorUserId(),
                                pool.getEventId(),
                                "Group Pool Deadline Reached",
                                pool.getTitle() + " did not reach its goal by the deadline. The couple is reviewing next steps.",
                                "POOL_INCOMPLETE",
                                "/pools/" + pool.getId(),
                                "pool-incomplete-guest-" + pool.getId() + "-" + c.getContributorUserId()
                        );
                    }
                }
                auditService.record(null, pool.getEventId(), "POOL_FUNDING_INCOMPLETE", "GIFT_POOL", pool.getId(), pool.getTitle());
            }
        }
    }

    // --- 4 Organizer Decisions for Incomplete Pools ---

    /** Decision A: Couple / Organizer completes the remaining balance themselves. */
    @Transactional
    public OrganizerPoolResponse completeRemainingAmount(UUID userId, UUID poolId, String idempotencyKey) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        if (pool.getStatus() != PoolStatus.FUNDING_INCOMPLETE && pool.getStatus() != PoolStatus.OPEN
                && pool.getStatus() != PoolStatus.DEADLINE_EXTENDED) {
            throw ApiException.conflict("INVALID_STATE", "Pool cannot be topped up in state " + pool.getStatus());
        }
        BigDecimal remaining = pool.getTargetAmount().subtract(pool.getCollectedAmount());
        if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.conflict("ALREADY_FUNDED", "Pool has already reached its target.");
        }

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = contributionRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return toOrganizerResponse(pool, activeContributorCount(poolId));
            }
        }

        UserEntity organizer = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        GiftContributionEntity topUp = new GiftContributionEntity();
        topUp.setPoolId(pool.getId());
        topUp.setEventId(pool.getEventId());
        topUp.setContributorUserId(userId);
        topUp.setContributorName(organizer.getFullName() + " (Organizer Top-Up)");
        topUp.setContributorEmail(organizer.getEmail());
        topUp.setAmount(remaining);
        topUp.setSplitType(SplitMode.CUSTOM);
        topUp.setAnonymous(false);
        topUp.setStatus(ContributionStatus.VERIFIED);
        topUp.setMessage("Organizer completed remaining balance");
        topUp.setIdempotencyKey(idempotencyKey);
        contributionRepository.save(topUp);

        pool.setOrganizerTopUpAmount(pool.getOrganizerTopUpAmount().add(remaining));
        pool.setCollectedAmount(pool.getTargetAmount());
        pool.setStatus(PoolStatus.FULLY_FUNDED);
        pool = poolRepository.save(pool);

        giftRepository.findByIdForUpdate(pool.getGiftId()).ifPresent(gift -> {
            gift.setStatus(GiftStatus.FULLY_FUNDED);
            giftRepository.save(gift);
        });

        auditService.record(userId, pool.getEventId(), "ORGANIZER_TOP_UP", "GIFT_POOL", poolId, "Completed remaining balance");
        return toOrganizerResponse(pool, activeContributorCount(poolId));
    }

    /** Decision B: Extend the deadline and reopen contributions. */
    @Transactional
    public OrganizerPoolResponse extendDeadline(UUID userId, UUID poolId, Instant newDeadline) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        if (newDeadline == null || !newDeadline.isAfter(Instant.now())) {
            throw ApiException.badRequest("INVALID_DEADLINE", "New deadline must be in the future.");
        }
        if (pool.getStatus() == PoolStatus.COMPLETED || pool.getStatus() == PoolStatus.CANCELLED
                || pool.getStatus() == PoolStatus.REFUND_PROCESSING) {
            throw ApiException.conflict("INVALID_STATE", "Cannot extend deadline in state " + pool.getStatus());
        }

        pool.setDeadline(newDeadline);
        pool.setStatus(PoolStatus.DEADLINE_EXTENDED);
        pool = poolRepository.save(pool);

        for (GiftContributionEntity c : contributionRepository.findByPoolIdOrderByCreatedAtDesc(poolId)) {
            notificationService.sendDeduplicated(
                    c.getContributorUserId(),
                    pool.getEventId(),
                    "Group Pool Deadline Extended",
                    "The contribution deadline for " + pool.getTitle() + " has been extended.",
                    "POOL_EXTENDED",
                    "/pools/" + pool.getId(),
                    "pool-ext-" + pool.getId() + "-" + newDeadline.getEpochSecond() + "-" + c.getContributorUserId()
            );
        }

        auditService.record(userId, pool.getEventId(), "POOL_DEADLINE_EXTENDED", "GIFT_POOL", poolId, newDeadline.toString());
        return toOrganizerResponse(pool, activeContributorCount(poolId));
    }

    /** Decision C: Select an alternative gift and request contributor consent. */
    @Transactional
    public OrganizerPoolResponse selectAlternativeGift(UUID userId, UUID poolId, UUID alternativeGiftId) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        if (pool.getStatus() != PoolStatus.FUNDING_INCOMPLETE
                && pool.getStatus() != PoolStatus.OPEN
                && pool.getStatus() != PoolStatus.DEADLINE_EXTENDED) {
            throw ApiException.conflict("INVALID_STATE", "Alternative gift can only be proposed for open, extended, or incomplete pools.");
        }
        GiftEntity replacement = giftRepository.findByIdForUpdate(alternativeGiftId)
                .orElseThrow(() -> ApiException.notFound("Replacement gift not found."));
        if (!replacement.getEventId().equals(pool.getEventId())) {
            throw ApiException.forbidden("Replacement gift must belong to the same wedding event.");
        }
        if (replacement.getStatus() != GiftStatus.AVAILABLE) {
            throw ApiException.conflict("GIFT_NOT_AVAILABLE", "Replacement gift must be Available.");
        }

        pool.setAlternativeGiftId(replacement.getId());
        pool.setStatus(PoolStatus.ALTERNATIVE_GIFT_PENDING);
        pool = poolRepository.save(pool);

        List<GiftContributionEntity> contributions = contributionRepository.findByPoolIdOrderByCreatedAtDesc(poolId);
        for (GiftContributionEntity c : contributions) {
            if (c.getStatus() == ContributionStatus.VERIFIED) {
                c.setReallocationConsentStatus(ReallocationConsentStatus.PENDING);
                notificationService.sendDeduplicated(
                        c.getContributorUserId(),
                        pool.getEventId(),
                        "Alternative Gift Proposed",
                        "The couple proposed switching " + pool.getTitle() + " to " + replacement.getTitle() + ". Please review and respond.",
                        "ALTERNATIVE_GIFT",
                        "/pools/" + pool.getId(),
                        "pool-alt-" + pool.getId() + "-" + replacement.getId() + "-" + c.getContributorUserId()
                );
            }
        }
        contributionRepository.saveAll(contributions);

        auditService.record(userId, pool.getEventId(), "ALTERNATIVE_GIFT_PROPOSED", "GIFT_POOL", poolId, replacement.getTitle());
        return toOrganizerResponse(pool, activeContributorCount(poolId));
    }

    @Transactional
    public GiftContributionEntity respondToReallocationConsent(UUID userId, UUID contributionId, boolean consent) {
        GiftContributionEntity contribution = contributionRepository.findById(contributionId)
                .orElseThrow(() -> ApiException.notFound("Contribution not found."));
        if (!contribution.getContributorUserId().equals(userId)) {
            throw ApiException.forbidden("You can only respond to your own contribution.");
        }
        contribution.setReallocationConsentStatus(
                consent ? ReallocationConsentStatus.CONSENTED : ReallocationConsentStatus.DECLINED
        );
        return contributionRepository.save(contribution);
    }

    /** Decision D: Cancel pool and initiate idempotent per-contribution refunds. */
    @Transactional
    public OrganizerPoolResponse cancelAndInitiateRefunds(UUID userId, UUID poolId) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        if (pool.getStatus() == PoolStatus.COMPLETED) {
            throw ApiException.conflict("ALREADY_COMPLETED", "Completed pools cannot be cancelled.");
        }

        List<GiftContributionEntity> contributions = contributionRepository.findByPoolIdOrderByCreatedAtDesc(poolId);
        boolean hasRefunds = false;

        for (GiftContributionEntity c : contributions) {
            if (c.getStatus() == ContributionStatus.VERIFIED) {
                hasRefunds = true;
                c.setStatus(ContributionStatus.REFUND_PENDING);

                // Prevent duplicate refunds using contribution_id + idempotency_key
                if (refundRepository.findByContributionId(c.getId()).isEmpty()) {
                    PoolRefundEntity refund = new PoolRefundEntity();
                    refund.setPoolId(pool.getId());
                    refund.setContributionId(c.getId());
                    refund.setUserId(c.getContributorUserId());
                    refund.setRefundableAmount(c.getAmount());
                    refund.setStatus(RefundStatus.PROCESSING);
                    refund.setIdempotencyKey("refund-" + c.getId());
                    refundRepository.save(refund);
                }

                notificationService.sendDeduplicated(
                        c.getContributorUserId(),
                        pool.getEventId(),
                        "Pool Cancelled — Refund Initiated",
                        pool.getTitle() + " was cancelled. Your refund is now processing.",
                        "POOL_REFUND",
                        "/pools/" + pool.getId(),
                        "pool-refund-init-" + c.getId()
                );
            } else if (c.getStatus() == ContributionStatus.PENDING_VERIFICATION) {
                c.setStatus(ContributionStatus.CANCELLED);
            }
        }
        contributionRepository.saveAll(contributions);

        if (hasRefunds) {
            // Keep gift locked until all refunds are resolved!
            pool.setStatus(PoolStatus.REFUND_PROCESSING);
            pool = poolRepository.save(pool);
        } else {
            pool.setStatus(PoolStatus.CANCELLED);
            pool = poolRepository.save(pool);
            releaseGiftIfUnresolvedPoolClosed(pool);
        }

        auditService.record(userId, pool.getEventId(), "POOL_REFUND_INITIATED", "GIFT_POOL", poolId, pool.getStatus().name());
        return toOrganizerResponse(pool, activeContributorCount(poolId));
    }

    /** Marks a refund COMPLETED (or FAILED) and releases the gift only when all refunds finish. */
    @Transactional
    public PoolRefundEntity updateRefundStatus(UUID userId, UUID refundId, RefundStatus nextStatus, String providerRefundId, String failureReason) {
        PoolRefundEntity refund = refundRepository.findById(refundId)
                .orElseThrow(() -> ApiException.notFound("Refund record not found."));
        GiftPoolEntity pool = requireOrganizerOrAdmin(refund.getPoolId(), userId);

        if (refund.getStatus() == RefundStatus.COMPLETED) {
            return refund; // Idempotent guard
        }

        refund.setStatus(nextStatus);
        refund.setProviderRefundId(providerRefundId);
        refund.setFailureReason(failureReason);
        refund = refundRepository.save(refund);

        if (nextStatus == RefundStatus.COMPLETED) {
            contributionRepository.findById(refund.getContributionId()).ifPresent(c -> {
                c.setStatus(ContributionStatus.REFUNDED);
                contributionRepository.save(c);
            });
            notificationService.sendDeduplicated(
                    refund.getUserId(),
                    pool.getEventId(),
                    "Refund Completed",
                    "Your refund for " + pool.getTitle() + " has been completed.",
                    "POOL_REFUND_DONE",
                    "/pools/" + pool.getId(),
                    "pool-refund-done-" + refund.getId()
            );
        }

        List<PoolRefundEntity> allRefunds = refundRepository.findByPoolIdOrderByCreatedAtDesc(pool.getId());
        boolean allDone = allRefunds.stream().allMatch(r -> r.getStatus() == RefundStatus.COMPLETED);
        if (allDone && pool.getStatus() == PoolStatus.REFUND_PROCESSING) {
            pool.setStatus(PoolStatus.CANCELLED);
            poolRepository.save(pool);
            releaseGiftIfUnresolvedPoolClosed(pool);
        }
        return refund;
    }

    @Transactional(readOnly = true)
    public List<PoolRefundEntity> listRefundsForPool(UUID userId, UUID poolId) {
        GiftPoolEntity pool = poolRepository.findById(poolId)
                .orElseThrow(() -> ApiException.notFound("Pool not found."));
        WeddingEventEntity event = eventService.requireMemberAccess(pool.getEventId(), userId);
        boolean isAdmin = eventService.isEventAdmin(event, userId);

        List<PoolRefundEntity> refunds = refundRepository.findByPoolIdOrderByCreatedAtDesc(poolId);
        if (isAdmin) return refunds;
        return refunds.stream().filter(r -> r.getUserId().equals(userId)).toList();
    }

    @Transactional
    public GiftPoolEntity markPoolPurchased(UUID userId, UUID poolId) {
        GiftPoolEntity pool = requireOrganizerOrAdmin(poolId, userId);
        if (pool.getStatus() != PoolStatus.FULLY_FUNDED) {
            throw ApiException.conflict(
                    "POOL_NOT_FULLY_FUNDED",
                    "Only fully funded pools can be marked as completed/purchased."
            );
        }
        pool.setStatus(PoolStatus.COMPLETED);
        pool = poolRepository.save(pool);

        giftRepository.findByIdForUpdate(pool.getGiftId()).ifPresent(gift -> {
            gift.setStatus(GiftStatus.PURCHASED);
            giftRepository.save(gift);
        });
        return pool;
    }

    @Transactional
    public GiftPoolEntity cancelPool(UUID userId, UUID poolId) {
        cancelAndInitiateRefunds(userId, poolId);
        return poolRepository.findById(poolId).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Object> listContributionViewsForPool(UUID userId, UUID poolId) {
        GiftPoolEntity pool = poolRepository.findById(poolId)
                .orElseThrow(() -> ApiException.notFound("Pool not found."));
        WeddingEventEntity event = eventService.requireMemberAccess(pool.getEventId(), userId);
        boolean isAdmin = eventService.isEventAdmin(event, userId);

        return contributionRepository.findByPoolIdOrderByCreatedAtDesc(poolId).stream()
                .map(c -> {
                    if (isAdmin) {
                        return (Object) new OrganizerContributionResponse(
                                c.getId(),
                                c.getPoolId(),
                                c.getContributorName(),
                                c.getContributorEmail(),
                                c.isAnonymous(),
                                c.getAmount(),
                                c.getSplitType(),
                                c.getStatus(),
                                c.getReallocationConsentStatus(),
                                c.getMessage(),
                                c.getCreatedAt()
                        );
                    }
                    boolean isOwn = c.getContributorUserId().equals(userId);
                    String displayName = (c.isAnonymous() && !isOwn)
                            ? "Anonymous Guest"
                            : c.getContributorName();
                    return (Object) new GuestContributionResponse(
                            c.getId(),
                            c.getPoolId(),
                            displayName,
                            c.getSplitType(),
                            c.getStatus(),
                            c.getReallocationConsentStatus(),
                            isOwn,
                            isOwn ? c.getAmount() : null,
                            c.getMessage(),
                            c.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<GiftContributionEntity> listMyContributions(UUID userId) {
        return contributionRepository.findByContributorUserIdOrderByCreatedAtDesc(userId);
    }

    private GiftPoolEntity requireOrganizerOrAdmin(UUID poolId, UUID userId) {
        GiftPoolEntity pool = poolRepository.findByIdForUpdate(poolId)
                .orElseThrow(() -> ApiException.notFound("Pool not found."));
        WeddingEventEntity event = eventService.requireMemberAccess(pool.getEventId(), userId);
        if (!pool.getOrganizerUserId().equals(userId) && !eventService.isEventAdmin(event, userId)) {
            throw ApiException.forbidden("Only the pool organizer or couple can perform this action.");
        }
        return pool;
    }

    private void releaseGiftIfUnresolvedPoolClosed(GiftPoolEntity pool) {
        giftRepository.findByIdForUpdate(pool.getGiftId()).ifPresent(gift -> {
            if (gift.getStatus() != GiftStatus.PURCHASED) {
                gift.setStatus(GiftStatus.AVAILABLE);
                gift.setGiftingMethod(GiftingMethod.NONE);
                giftRepository.save(gift);
            }
        });
    }

    private int activeContributorCount(UUID poolId) {
        return (int) contributionRepository.findByPoolIdOrderByCreatedAtDesc(poolId)
                .stream()
                .filter(c -> c.getStatus() != ContributionStatus.CANCELLED
                        && c.getStatus() != ContributionStatus.FAILED)
                .count();
    }

    private static GuestPoolResponse toGuestResponse(GiftPoolEntity pool, int contributorCount) {
        int pct = computePercentage(pool);
        Integer exposedPct = (pool.getFinancialPrivacyMode() == FinancialPrivacyMode.SHOW_PROGRESS
                || pool.getFinancialPrivacyMode() == FinancialPrivacyMode.SHOW_COLLECTED_AMOUNT)
                ? pct
                : null;
        BigDecimal exposedCollected =
                pool.getFinancialPrivacyMode() == FinancialPrivacyMode.SHOW_COLLECTED_AMOUNT
                        ? pool.getCollectedAmount()
                        : null;

        return new GuestPoolResponse(
                pool.getId(),
                pool.getGiftId(),
                pool.getEventId(),
                pool.getAlternativeGiftId(),
                pool.getTitle(),
                pool.getDescription(),
                pool.getOrganizerName(),
                pool.getSplitMode(),
                pool.getStatus(),
                pool.getFinancialPrivacyMode(),
                contributorCount,
                pool.getDeadline(),
                pool.getCreatedAt(),
                exposedPct,
                exposedCollected
        );
    }

    private static OrganizerPoolResponse toOrganizerResponse(GiftPoolEntity pool, int contributorCount) {
        BigDecimal remaining = pool.getTargetAmount().subtract(pool.getCollectedAmount()).max(BigDecimal.ZERO);
        return new OrganizerPoolResponse(
                pool.getId(),
                pool.getGiftId(),
                pool.getEventId(),
                pool.getAlternativeGiftId(),
                pool.getTitle(),
                pool.getDescription(),
                pool.getOrganizerName(),
                pool.getSplitMode(),
                pool.getStatus(),
                pool.getFinancialPrivacyMode(),
                pool.getPlannedParticipants(),
                contributorCount,
                pool.getTargetAmount(),
                pool.getCollectedAmount(),
                remaining,
                pool.getOrganizerTopUpAmount(),
                computePercentage(pool),
                pool.getDeadline(),
                pool.getCreatedAt()
        );
    }

    private static int computePercentage(GiftPoolEntity pool) {
        if (pool.getTargetAmount().compareTo(BigDecimal.ZERO) <= 0) return 0;
        return pool.getCollectedAmount()
                .multiply(BigDecimal.valueOf(100))
                .divide(pool.getTargetAmount(), 0, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(100))
                .intValue();
    }
}
