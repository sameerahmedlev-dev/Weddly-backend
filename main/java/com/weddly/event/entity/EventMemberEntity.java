package com.weddly.event.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "event_members", uniqueConstraints = {
        @UniqueConstraint(name = "uq_event_member_email", columnNames = {"event_id", "guest_email"})
})
public class EventMemberEntity {

    public enum MemberRole { COUPLE_HOST, ORGANIZER, GUEST }
    public enum GuestSide { BRIDE, GROOM, FRIENDS }
    public enum RsvpStatus { CONFIRMED, PENDING, DECLINED }
    public enum ApprovalStatus { PENDING_APPROVAL, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "guest_name", nullable = false, length = 120)
    private String guestName;

    @Column(name = "guest_email", length = 180)
    private String guestEmail;

    @Column(name = "guest_phone", length = 30)
    private String guestPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "member_role", nullable = false, length = 32)
    private MemberRole memberRole = MemberRole.GUEST;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private GuestSide side = GuestSide.FRIENDS;

    @Enumerated(EnumType.STRING)
    @Column(name = "rsvp_status", nullable = false, length = 24)
    private RsvpStatus rsvpStatus = RsvpStatus.PENDING;

    @Column(name = "group_label", length = 80)
    private String groupLabel;

    @Column(name = "plus_ones", nullable = false)
    private int plusOnes = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 24)
    private ApprovalStatus approvalStatus = ApprovalStatus.APPROVED;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified = false;

    @Column(name = "registered_at", nullable = false, updatable = false)
    private Instant registeredAt = Instant.now();

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public boolean isActive() { return revokedAt == null && approvalStatus == ApprovalStatus.APPROVED; }
    public boolean isAdminMember() {
        return isActive() && (memberRole == MemberRole.COUPLE_HOST || memberRole == MemberRole.ORGANIZER);
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getGuestName() { return guestName; }
    public void setGuestName(String guestName) { this.guestName = guestName; }
    public String getGuestEmail() { return guestEmail; }
    public void setGuestEmail(String guestEmail) { this.guestEmail = guestEmail; }
    public String getGuestPhone() { return guestPhone; }
    public void setGuestPhone(String guestPhone) { this.guestPhone = guestPhone; }
    public MemberRole getMemberRole() { return memberRole; }
    public void setMemberRole(MemberRole memberRole) { this.memberRole = memberRole; }
    public GuestSide getSide() { return side; }
    public void setSide(GuestSide side) { this.side = side; }
    public RsvpStatus getRsvpStatus() { return rsvpStatus; }
    public void setRsvpStatus(RsvpStatus rsvpStatus) { this.rsvpStatus = rsvpStatus; }
    public String getGroupLabel() { return groupLabel; }
    public void setGroupLabel(String groupLabel) { this.groupLabel = groupLabel; }
    public int getPlusOnes() { return plusOnes; }
    public void setPlusOnes(int plusOnes) { this.plusOnes = plusOnes; }
    public ApprovalStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(ApprovalStatus approvalStatus) { this.approvalStatus = approvalStatus; }
    public boolean isMobileVerified() { return mobileVerified; }
    public void setMobileVerified(boolean mobileVerified) { this.mobileVerified = mobileVerified; }
    public Instant getRegisteredAt() { return registeredAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
}
