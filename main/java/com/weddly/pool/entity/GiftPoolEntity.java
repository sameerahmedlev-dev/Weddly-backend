package com.weddly.pool.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gift_pools")
public class GiftPoolEntity {

    public enum SplitMode { EQUAL, CUSTOM, ANY_AMOUNT }
    public enum PoolStatus {
        OPEN,
        FULLY_FUNDED,
        FUNDING_INCOMPLETE,
        DEADLINE_EXTENDED,
        ALTERNATIVE_GIFT_PENDING,
        REFUND_PROCESSING,
        CANCELLED,
        COMPLETED,
        UNAVAILABLE
    }
    public enum FinancialPrivacyMode { HIDE_ALL, SHOW_PROGRESS, SHOW_COLLECTED_AMOUNT }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "gift_id", nullable = false)
    private UUID giftId;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "organizer_user_id", nullable = false)
    private UUID organizerUserId;

    @Column(name = "organizer_name", nullable = false, length = 120)
    private String organizerName;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "target_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal targetAmount;

    @Column(name = "collected_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal collectedAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_mode", nullable = false, length = 24)
    private SplitMode splitMode = SplitMode.CUSTOM;

    @Column(name = "planned_participants", nullable = false)
    private int plannedParticipants = 4;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PoolStatus status = PoolStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "financial_privacy_mode", nullable = false, length = 32)
    private FinancialPrivacyMode financialPrivacyMode = FinancialPrivacyMode.HIDE_ALL;

    @Column(name = "alternative_gift_id")
    private UUID alternativeGiftId;

    @Column(name = "organizer_top_up_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal organizerTopUpAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    private Instant deadline;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "idempotency_key", unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getGiftId() { return giftId; }
    public void setGiftId(UUID giftId) { this.giftId = giftId; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public UUID getOrganizerUserId() { return organizerUserId; }
    public void setOrganizerUserId(UUID organizerUserId) { this.organizerUserId = organizerUserId; }
    public String getOrganizerName() { return organizerName; }
    public void setOrganizerName(String organizerName) { this.organizerName = organizerName; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getTargetAmount() { return targetAmount; }
    public void setTargetAmount(BigDecimal targetAmount) { this.targetAmount = targetAmount; }
    public BigDecimal getCollectedAmount() { return collectedAmount; }
    public void setCollectedAmount(BigDecimal collectedAmount) { this.collectedAmount = collectedAmount; }
    public SplitMode getSplitMode() { return splitMode; }
    public void setSplitMode(SplitMode splitMode) { this.splitMode = splitMode; }
    public int getPlannedParticipants() { return plannedParticipants; }
    public void setPlannedParticipants(int plannedParticipants) { this.plannedParticipants = plannedParticipants; }
    public PoolStatus getStatus() { return status; }
    public void setStatus(PoolStatus status) { this.status = status; }
    public FinancialPrivacyMode getFinancialPrivacyMode() { return financialPrivacyMode; }
    public void setFinancialPrivacyMode(FinancialPrivacyMode financialPrivacyMode) { this.financialPrivacyMode = financialPrivacyMode; }
    public UUID getAlternativeGiftId() { return alternativeGiftId; }
    public void setAlternativeGiftId(UUID alternativeGiftId) { this.alternativeGiftId = alternativeGiftId; }
    public BigDecimal getOrganizerTopUpAmount() { return organizerTopUpAmount; }
    public void setOrganizerTopUpAmount(BigDecimal organizerTopUpAmount) { this.organizerTopUpAmount = organizerTopUpAmount; }
    public Instant getDeadline() { return deadline; }
    public void setDeadline(Instant deadline) { this.deadline = deadline; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Instant getCreatedAt() { return createdAt; }
}
