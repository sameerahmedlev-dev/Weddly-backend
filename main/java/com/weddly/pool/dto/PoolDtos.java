package com.weddly.pool.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.weddly.pool.entity.GiftContributionEntity.ContributionStatus;
import com.weddly.pool.entity.GiftContributionEntity.ReallocationConsentStatus;
import com.weddly.pool.entity.GiftPoolEntity.FinancialPrivacyMode;
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PoolDtos {
    private PoolDtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GuestPoolResponse(
            UUID id,
            UUID giftId,
            UUID eventId,
            UUID alternativeGiftId,
            String title,
            String description,
            String organizerName,
            SplitMode splitMode,
            PoolStatus status,
            FinancialPrivacyMode financialPrivacyMode,
            int contributorCount,
            Instant deadline,
            Instant createdAt,
            Integer progressPercentage,
            BigDecimal collectedAmount
    ) {}

    public record OrganizerPoolResponse(
            UUID id,
            UUID giftId,
            UUID eventId,
            UUID alternativeGiftId,
            String title,
            String description,
            String organizerName,
            SplitMode splitMode,
            PoolStatus status,
            FinancialPrivacyMode financialPrivacyMode,
            int plannedParticipants,
            int contributorCount,
            BigDecimal targetAmount,
            BigDecimal collectedAmount,
            BigDecimal remainingAmount,
            BigDecimal organizerTopUpAmount,
            int progressPercentage,
            Instant deadline,
            Instant createdAt
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GuestContributionResponse(
            UUID id,
            UUID poolId,
            String contributorDisplayName,
            SplitMode splitType,
            ContributionStatus status,
            ReallocationConsentStatus reallocationConsentStatus,
            boolean isOwnContribution,
            BigDecimal ownAmount,
            String message,
            Instant createdAt
    ) {}

    public record OrganizerContributionResponse(
            UUID id,
            UUID poolId,
            String contributorName,
            String contributorEmail,
            boolean anonymousToGuests,
            BigDecimal amount,
            SplitMode splitType,
            ContributionStatus status,
            ReallocationConsentStatus reallocationConsentStatus,
            String message,
            Instant createdAt
    ) {}
}
