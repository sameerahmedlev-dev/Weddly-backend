package com.weddly.event.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "wedding_events")
public class WeddingEventEntity {

    public enum InvitationAccessMode { OPEN, APPROVAL_REQUIRED, INVITATION_CODE }
    public enum RegistrationStatus { ACTIVE, PAUSED, DISABLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 180)
    private String title;

    @Column(name = "partner_one", nullable = false, length = 80)
    private String partnerOne;

    @Column(name = "partner_two", nullable = false, length = 80)
    private String partnerTwo;

    @Column(name = "event_date", nullable = false)
    private Instant eventDate;

    @Column(nullable = false, length = 200)
    private String venue;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(name = "welcome_note", columnDefinition = "TEXT")
    private String welcomeNote;

    @Column(name = "cover_image_url")
    private String coverImageUrl;

    @Column(name = "invite_code", nullable = false, unique = true, length = 40)
    private String inviteCode;

    @Column(name = "registry_enabled", nullable = false)
    private boolean registryEnabled = true;

    @Column(name = "reservation_expiry_hours", nullable = false)
    private int reservationExpiryHours = 48;

    @Enumerated(EnumType.STRING)
    @Column(name = "invitation_access_mode", nullable = false, length = 32)
    private InvitationAccessMode invitationAccessMode = InvitationAccessMode.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "registration_status", nullable = false, length = 24)
    private RegistrationStatus registrationStatus = RegistrationStatus.ACTIVE;

    @Column(name = "public_invite_token", unique = true, length = 128)
    private String publicInviteToken;

    @Column(name = "public_invite_token_hash", unique = true, length = 128)
    private String publicInviteTokenHash;

    @Column(name = "public_invite_expires_at")
    private Instant publicInviteExpiresAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(UUID ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getPartnerOne() { return partnerOne; }
    public void setPartnerOne(String partnerOne) { this.partnerOne = partnerOne; }
    public String getPartnerTwo() { return partnerTwo; }
    public void setPartnerTwo(String partnerTwo) { this.partnerTwo = partnerTwo; }
    public Instant getEventDate() { return eventDate; }
    public void setEventDate(Instant eventDate) { this.eventDate = eventDate; }
    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getWelcomeNote() { return welcomeNote; }
    public void setWelcomeNote(String welcomeNote) { this.welcomeNote = welcomeNote; }
    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }
    public String getInviteCode() { return inviteCode; }
    public void setInviteCode(String inviteCode) { this.inviteCode = inviteCode; }
    public boolean isRegistryEnabled() { return registryEnabled; }
    public void setRegistryEnabled(boolean registryEnabled) { this.registryEnabled = registryEnabled; }
    public int getReservationExpiryHours() { return reservationExpiryHours; }
    public void setReservationExpiryHours(int reservationExpiryHours) { this.reservationExpiryHours = reservationExpiryHours; }
    public InvitationAccessMode getInvitationAccessMode() { return invitationAccessMode; }
    public void setInvitationAccessMode(InvitationAccessMode mode) { this.invitationAccessMode = mode; }
    public RegistrationStatus getRegistrationStatus() { return registrationStatus; }
    public void setRegistrationStatus(RegistrationStatus status) { this.registrationStatus = status; }
    public String getPublicInviteToken() { return publicInviteToken; }
    public void setPublicInviteToken(String publicInviteToken) { this.publicInviteToken = publicInviteToken; }
    public String getPublicInviteTokenHash() { return publicInviteTokenHash; }
    public void setPublicInviteTokenHash(String publicInviteTokenHash) { this.publicInviteTokenHash = publicInviteTokenHash; }
    public Instant getPublicInviteExpiresAt() { return publicInviteExpiresAt; }
    public void setPublicInviteExpiresAt(Instant publicInviteExpiresAt) { this.publicInviteExpiresAt = publicInviteExpiresAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
