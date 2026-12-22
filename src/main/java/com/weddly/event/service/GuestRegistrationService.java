package com.weddly.event.service;

import com.weddly.audit.AuditService;
import com.weddly.auth.entity.RefreshTokenEntity;
import com.weddly.auth.entity.Role;
import com.weddly.auth.entity.UserEntity;
import com.weddly.auth.repository.RefreshTokenRepository;
import com.weddly.auth.repository.UserRepository;
import com.weddly.auth.service.AuthService;
import com.weddly.common.ApiException;
import com.weddly.event.entity.EventMemberEntity;
import com.weddly.event.entity.EventMemberEntity.ApprovalStatus;
import com.weddly.event.entity.EventMemberEntity.GuestSide;
import com.weddly.event.entity.EventMemberEntity.MemberRole;
import com.weddly.event.entity.EventMemberEntity.RsvpStatus;
import com.weddly.event.entity.WeddingEventEntity;
import com.weddly.event.entity.WeddingEventEntity.InvitationAccessMode;
import com.weddly.event.entity.WeddingEventEntity.RegistrationStatus;
import com.weddly.event.repository.EventMemberRepository;
import com.weddly.event.repository.WeddingEventRepository;
import com.weddly.notification.service.NotificationService;
import com.weddly.security.JwtService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class GuestRegistrationService {

    public record InvitationSettingsResponse(
            UUID eventId,
            String invitationUrl,
            String qrPayload,
            String inviteCode,
            InvitationAccessMode accessMode,
            RegistrationStatus registrationStatus,
            Instant expiresAt
    ) {}

    public record PublicInvitationView(
            UUID eventId,
            String title,
            String partnerOne,
            String partnerTwo,
            Instant eventDate,
            String venue,
            String city,
            String welcomeNote,
            String coverImageUrl,
            InvitationAccessMode accessMode,
            RegistrationStatus registrationStatus
    ) {}

    public record SelfRegistrationResult(
            UUID eventId,
            UUID memberId,
            ApprovalStatus approvalStatus,
            String accessToken,
            String refreshToken,
            String message
    ) {}

    public record GuestDashboardResponse(
            long totalRegistered,
            long verifiedCount,
            long pendingApprovalCount,
            long declinedCount,
            Page<GuestListItem> guests
    ) {}

    public record GuestListItem(
            UUID id,
            String name,
            String phone,
            String email,
            RsvpStatus rsvpStatus,
            ApprovalStatus approvalStatus,
            boolean mobileVerified,
            Instant registeredAt
    ) {}

    private final WeddingEventRepository eventRepository;
    private final EventMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EventService eventService;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final NotificationService notificationService;
    private final AuditService auditService;

    public GuestRegistrationService(
            WeddingEventRepository eventRepository,
            EventMemberRepository memberRepository,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            EventService eventService,
            OtpService otpService,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            NotificationService notificationService,
            AuditService auditService
    ) {
        this.eventRepository = eventRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.eventService = eventService;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.notificationService = notificationService;
        this.auditService = auditService;
    }

    // --- Host Invitation Link & Settings ---

    @Transactional(readOnly = true)
    public InvitationSettingsResponse getInvitationSettings(UUID userId, UUID eventId) {
        WeddingEventEntity event = eventService.requireAdminAccess(eventId, userId);
        return toSettingsResponse(event);
    }

    @Transactional
    public InvitationSettingsResponse updateInvitationSettings(
            UUID userId,
            UUID eventId,
            InvitationAccessMode accessMode,
            RegistrationStatus registrationStatus
    ) {
        WeddingEventEntity event = eventService.requireAdminAccess(eventId, userId);
        if (accessMode != null) event.setInvitationAccessMode(accessMode);
        if (registrationStatus != null) event.setRegistrationStatus(registrationStatus);
        event = eventRepository.save(event);
        auditService.record(userId, eventId, "INVITE_SETTINGS_UPDATED", "EVENT", eventId,
                event.getInvitationAccessMode() + ":" + event.getRegistrationStatus());
        return toSettingsResponse(event);
    }

    @Transactional
    public InvitationSettingsResponse regenerateInvitationLink(UUID userId, UUID eventId) {
        WeddingEventEntity event = eventService.requireAdminAccess(eventId, userId);
        String nextToken = jwtService.generateOpaqueToken();
        event.setPublicInviteToken(nextToken);
        event.setPublicInviteTokenHash(jwtService.sha256(nextToken));
        event.setPublicInviteExpiresAt(event.getEventDate().plus(30, ChronoUnit.DAYS));
        event = eventRepository.save(event);
        auditService.record(userId, eventId, "INVITE_LINK_REGENERATED", "EVENT", eventId, null);
        return toSettingsResponse(event);
    }

    // --- Public Invitation & Self-Registration ---

    @Transactional(readOnly = true)
    public PublicInvitationView getPublicInvitation(String rawToken) {
        WeddingEventEntity event = resolveValidPublicInvite(rawToken, false);
        return new PublicInvitationView(
                event.getId(),
                event.getTitle(),
                event.getPartnerOne(),
                event.getPartnerTwo(),
                event.getEventDate(),
                event.getVenue(),
                event.getCity(),
                event.getWelcomeNote(),
                event.getCoverImageUrl(),
                event.getInvitationAccessMode(),
                event.getRegistrationStatus()
        );
    }

    @Transactional
    public String requestRegistrationOtp(String rawToken, String rawPhone, String inviteCode, String idempotencyKey) {
        WeddingEventEntity event = resolveValidPublicInvite(rawToken, true);
        if (event.getInvitationAccessMode() == InvitationAccessMode.INVITATION_CODE) {
            if (inviteCode == null || !event.getInviteCode().equalsIgnoreCase(inviteCode.trim())) {
                throw ApiException.forbidden("Invalid wedding invitation code.");
            }
        }
        String phone = normalizePhone(rawPhone);
        if (memberRepository.findByEventIdAndGuestPhoneAndRevokedAtIsNull(event.getId(), phone).isPresent()) {
            throw ApiException.conflict("ALREADY_REGISTERED", "This mobile number is already registered for this wedding.");
        }
        return otpService.createAndDispatchOtp(event.getId(), phone, idempotencyKey);
    }

    @Transactional
    public SelfRegistrationResult completeSelfRegistration(
            String rawToken,
            String fullName,
            String rawPhone,
            String optionalEmail,
            String otpCode,
            String inviteCode,
            GuestSide side,
            int plusOnes
    ) {
        WeddingEventEntity event = resolveValidPublicInvite(rawToken, true);
        if (event.getInvitationAccessMode() == InvitationAccessMode.INVITATION_CODE) {
            if (inviteCode == null || !event.getInviteCode().equalsIgnoreCase(inviteCode.trim())) {
                throw ApiException.forbidden("Invalid wedding invitation code.");
            }
        }

        String phone = normalizePhone(rawPhone);
        String cleanEmail = (optionalEmail == null || optionalEmail.isBlank())
                ? null
                : optionalEmail.trim().toLowerCase();

        // Enforce OTP verification before creating/linking account or membership
        otpService.verifyOtp(event.getId(), phone, otpCode);

        // Prevent duplicate registration for the same event
        if (memberRepository.findByEventIdAndGuestPhoneAndRevokedAtIsNull(event.getId(), phone).isPresent()) {
            throw ApiException.conflict("ALREADY_REGISTERED", "You are already registered for this wedding.");
        }

        // Maintain ONE Weddly account per person (match by phone, then optional email)
        UserEntity user = userRepository.findByPhoneAndDeletedAtIsNull(phone)
                .or(() -> cleanEmail != null ? userRepository.findByEmailIgnoreCaseAndDeletedAtIsNull(cleanEmail) : java.util.Optional.empty())
                .orElseGet(() -> {
                    UserEntity created = new UserEntity();
                    created.setFullName(fullName.trim());
                    created.setPhone(phone);
                    created.setEmail(cleanEmail);
                    created.setPasswordHash(passwordEncoder.encode(jwtService.generateOpaqueToken()));
                    created.setRoles(Set.of(Role.GUEST));
                    return userRepository.save(created);
                });

        if (memberRepository.findByEventIdAndUserIdAndRevokedAtIsNull(event.getId(), user.getId()).isPresent()) {
            throw ApiException.conflict("ALREADY_REGISTERED", "Your Weddly account is already registered for this wedding.");
        }

        ApprovalStatus approvalStatus = event.getInvitationAccessMode() == InvitationAccessMode.APPROVAL_REQUIRED
                ? ApprovalStatus.PENDING_APPROVAL
                : ApprovalStatus.APPROVED;

        EventMemberEntity member = new EventMemberEntity();
        member.setEventId(event.getId());
        member.setUserId(user.getId());
        member.setGuestName(fullName.trim());
        member.setGuestPhone(phone);
        member.setGuestEmail(cleanEmail);
        member.setMemberRole(MemberRole.GUEST);
        member.setSide(side != null ? side : GuestSide.FRIENDS);
        member.setRsvpStatus(RsvpStatus.CONFIRMED);
        member.setPlusOnes(Math.max(0, plusOnes));
        member.setApprovalStatus(approvalStatus);
        member.setMobileVerified(true);
        member = memberRepository.save(member);

        notificationService.sendDeduplicated(
                event.getOwnerUserId(),
                event.getId(),
                approvalStatus == ApprovalStatus.PENDING_APPROVAL
                        ? "New Guest Approval Request"
                        : "New Guest Registered",
                fullName.trim() + " registered via your wedding invitation link.",
                "GUEST_REGISTRATION",
                "/host/guests",
                "guest-reg-" + member.getId()
        );
        auditService.record(user.getId(), event.getId(), "GUEST_SELF_REGISTERED", "EVENT_MEMBER", member.getId(), approvalStatus.name());

        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail() != null ? user.getEmail() : phone, user.getRoles());
        String rawRefresh = jwtService.generateOpaqueToken();
        RefreshTokenEntity rt = new RefreshTokenEntity();
        rt.setUser(user);
        rt.setTokenHash(jwtService.sha256(rawRefresh));
        rt.setExpiresAt(Instant.now().plusMillis(jwtService.getRefreshExpirationMs()));
        refreshTokenRepository.save(rt);

        String message = approvalStatus == ApprovalStatus.PENDING_APPROVAL
                ? "Registration submitted and awaiting host approval."
                : "Welcome! You are now registered for " + event.getTitle() + ".";

        return new SelfRegistrationResult(event.getId(), member.getId(), approvalStatus, accessToken, rawRefresh, message);
    }

    // --- Host Guest Management Dashboard ---

    @Transactional(readOnly = true)
    public GuestDashboardResponse getGuestDashboard(
            UUID userId,
            UUID eventId,
            ApprovalStatus approvalStatus,
            RsvpStatus rsvpStatus,
            String search,
            Pageable pageable
    ) {
        eventService.requireAdminAccess(eventId, userId);
        List<EventMemberEntity> all = memberRepository.findByEventIdAndRevokedAtIsNullOrderByCreatedAtDesc(eventId);
        long verifiedCount = all.stream().filter(m -> m.isMobileVerified() && m.getApprovalStatus() == ApprovalStatus.APPROVED).count();
        long pendingCount = all.stream().filter(m -> m.getApprovalStatus() == ApprovalStatus.PENDING_APPROVAL).count();
        long declinedCount = all.stream().filter(m -> m.getRsvpStatus() == RsvpStatus.DECLINED || m.getApprovalStatus() == ApprovalStatus.REJECTED).count();

        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<GuestListItem> page = memberRepository
                .searchGuests(eventId, approvalStatus, rsvpStatus, cleanSearch, pageable)
                .map(m -> new GuestListItem(
                        m.getId(),
                        m.getGuestName(),
                        m.getGuestPhone(),
                        m.getGuestEmail(),
                        m.getRsvpStatus(),
                        m.getApprovalStatus(),
                        m.isMobileVerified(),
                        m.getRegisteredAt()
                ));

        return new GuestDashboardResponse(all.size(), verifiedCount, pendingCount, declinedCount, page);
    }

    @Transactional
    public EventMemberEntity updateApproval(UUID userId, UUID eventId, UUID guestId, boolean approve) {
        WeddingEventEntity event = eventService.requireAdminAccess(eventId, userId);
        EventMemberEntity member = memberRepository.findByIdAndEventId(guestId, eventId)
                .orElseThrow(() -> ApiException.notFound("Guest registration not found."));
        member.setApprovalStatus(approve ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED);
        member = memberRepository.save(member);

        if (member.getUserId() != null) {
            notificationService.sendDeduplicated(
                    member.getUserId(),
                    eventId,
                    approve ? "Invitation Approved!" : "Registration Update",
                    approve
                            ? "You now have access to " + event.getTitle() + "'s gift registry."
                            : "Your registration request for " + event.getTitle() + " was declined.",
                    "GUEST_APPROVAL",
                    "/guest/home",
                    "guest-approval-" + member.getId() + "-" + member.getApprovalStatus()
            );
        }
        return member;
    }

    private WeddingEventEntity resolveValidPublicInvite(String rawToken, boolean requireActiveRegistration) {
        String hash = jwtService.sha256(rawToken.trim());
        WeddingEventEntity event = eventRepository.findByPublicInviteTokenHashAndDeletedAtIsNull(hash)
                .orElseThrow(() -> ApiException.notFound("Invitation link is invalid or has been regenerated."));

        if (event.getPublicInviteExpiresAt() != null && Instant.now().isAfter(event.getPublicInviteExpiresAt())) {
            throw ApiException.badRequest("INVITATION_EXPIRED", "This wedding invitation link has expired.");
        }
        if (event.getRegistrationStatus() == RegistrationStatus.DISABLED) {
            throw ApiException.forbidden("This wedding invitation link has been disabled by the host.");
        }
        if (requireActiveRegistration && event.getRegistrationStatus() == RegistrationStatus.PAUSED) {
            throw ApiException.conflict("REGISTRATION_PAUSED", "Guest registration is currently paused by the host.");
        }
        return event;
    }

    private static String normalizePhone(String rawPhone) {
        if (rawPhone == null) throw ApiException.badRequest("INVALID_PHONE", "Mobile number is required.");
        String cleaned = rawPhone.replaceAll("[^+0-9]", "");
        if (cleaned.length() < 8 || cleaned.length() > 15) {
            throw ApiException.badRequest("INVALID_PHONE", "Enter a valid mobile number.");
        }
        return cleaned;
    }

    private static InvitationSettingsResponse toSettingsResponse(WeddingEventEntity event) {
        String token = event.getPublicInviteToken() != null ? event.getPublicInviteToken() : "";
        String url = "https://weddly.app/invite/" + token;
        return new InvitationSettingsResponse(
                event.getId(),
                url,
                url,
                event.getInviteCode(),
                event.getInvitationAccessMode(),
                event.getRegistrationStatus(),
                event.getPublicInviteExpiresAt()
        );
    }
}
