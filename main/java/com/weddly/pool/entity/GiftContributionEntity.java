package com.weddly.pool.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gift_contributions")
public class GiftContributionEntity {

    public enum ContributionStatus {
        PENDING_VERIFICATION,
        VERIFIED,
        FAILED,
        CANCELLED,
        REFUND_PENDING,
        REFUNDED
    }

    public enum ReallocationConsentStatus {
        NONE,
        PENDING,
        CONSENTED,
        DECLINED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "pool_id", nullable = false)
    private UUID poolId;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "contributor_user_id", nullable = false)
    private UUID contributorUserId;

    @Column(name = "contributor_name", nullable = false, length = 120)
    private String contributorName;

    @Column(name = "contributor_email", nullable = false, length = 180)
    private String contributorEmail;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 24)
    private GiftPoolEntity.SplitMode splitType;

    @Column(name = "is_anonymous", nullable = false)
    private boolean anonymous = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ContributionStatus status = ContributionStatus.PENDING_VERIFICATION;

    @Enumerated(EnumType.STRING)
    @Column(name = "reallocation_consent_status", nullable = false, length = 24)
    private ReallocationConsentStatus reallocationConsentStatus = ReallocationConsentStatus.NONE;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Column(name = "idempotency_key", unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getPoolId() { return poolId; }
    public void setPoolId(UUID poolId) { this.poolId = poolId; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public UUID getContributorUserId() { return contributorUserId; }
    public void setContributorUserId(UUID contributorUserId) { this.contributorUserId = contributorUserId; }
    public String getContributorName() { return contributorName; }
    public void setContributorName(String contributorName) { this.contributorName = contributorName; }
    public String getContributorEmail() { return contributorEmail; }
    public void setContributorEmail(String contributorEmail) { this.contributorEmail = contributorEmail; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public GiftPoolEntity.SplitMode getSplitType() { return splitType; }
    public void setSplitType(GiftPoolEntity.SplitMode splitType) { this.splitType = splitType; }
    public boolean isAnonymous() { return anonymous; }
    public void setAnonymous(boolean anonymous) { this.anonymous = anonymous; }
    public ContributionStatus getStatus() { return status; }
    public void setStatus(ContributionStatus status) { this.status = status; }
    public ReallocationConsentStatus getReallocationConsentStatus() { return reallocationConsentStatus; }
    public void setReallocationConsentStatus(ReallocationConsentStatus s) { this.reallocationConsentStatus = s; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
}
