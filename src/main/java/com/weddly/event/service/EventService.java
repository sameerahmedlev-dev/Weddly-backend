package com.weddly.event.service;

import com.weddly.audit.AuditService;
import com.weddly.auth.entity.UserEntity;
import com.weddly.auth.repository.UserRepository;
import com.weddly.common.ApiException;
import com.weddly.event.dto.EventDtos.*;
import com.weddly.event.entity.*;
import com.weddly.event.repository.*;
import com.weddly.security.JwtService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class EventService {

    private final WeddingEventRepository eventRepository;
    private final EventMemberRepository memberRepository;
    private final GuestInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final AuditService auditService;

    public EventService(
            WeddingEventRepository eventRepository,
            EventMemberRepository memberRepository,
            GuestInvitationRepository invitationRepository,
            UserRepository userRepository,
            JwtService jwtService,
            AuditService auditService
    ) {
        this.eventRepository = eventRepository;
        this.memberRepository = memberRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<EventResponse> listAccessibleEvents(UUID userId) {
        return eventRepository.findAccessibleByUser(userId).stream()
                .map(e -> toEventResponse(e, isEventAdmin(e, userId)))
                .toList();
    }

    @Transactional
    public EventResponse createEvent(UUID userId, CreateEventRequest req) {
        UserEntity owner = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        WeddingEventEntity event = new WeddingEventEntity();
        event.setOwnerUserId(userId);
        event.setTitle(req.title().trim());
        event.setPartnerOne(req.partnerOne().trim());
        event.setPartnerTwo(req.partnerTwo().trim());
        event.setEventDate(req.eventDate());
        event.setVenue(req.venue().trim());
        event.setCity(req.city().trim());
        event.setWelcomeNote(req.welcomeNote());
        event.setCoverImageUrl(req.coverImageUrl());
        event.setReservationExpiryHours(req.reservationExpiryHours() != null && req.reservationExpiryHours() == 24 ? 24 : 48);
        event.setInviteCode(generateUniqueInviteCode(req.partnerOne(), req.partnerTwo()));
        String publicToken = jwtService.generateOpaqueToken();
        event.setPublicInviteToken(publicToken);
        event.setPublicInviteTokenHash(jwtService.sha256(publicToken));
        event.setPublicInviteExpiresAt(req.eventDate().plus(30, ChronoUnit.DAYS));
        event = eventRepository.save(event);

        EventMemberEntity host = new EventMemberEntity();
        host.setEventId(event.getId());
        host.setUserId(userId);
        host.setGuestName(owner.getFullName());
        host.setGuestEmail(owner.getEmail());
        host.setMemberRole(EventMemberEntity.MemberRole.COUPLE_HOST);
        host.setRsvpStatus(EventMemberEntity.RsvpStatus.CONFIRMED);
        memberRepository.save(host);

        auditService.record(userId, event.getId(), "EVENT_CREATED", "EVENT", event.getId(), event.getTitle());
        return toEventResponse(event, true);
    }

    @Transactional
    public EventResponse updateEvent(UUID userId, UUID eventId, UpdateEventRequest req) {
        WeddingEventEntity event = requireAdminAccess(eventId, userId);
        event.setTitle(req.title().trim());
        event.setPartnerOne(req.partnerOne().trim());
        event.setPartnerTwo(req.partnerTwo().trim());
        event.setEventDate(req.eventDate());
        event.setVenue(req.venue().trim());
        event.setCity(req.city().trim());
        event.setWelcomeNote(req.welcomeNote());
        if (req.coverImageUrl() != null) event.setCoverImageUrl(req.coverImageUrl());
        if (req.registryEnabled() != null) event.setRegistryEnabled(req.registryEnabled());
        if (req.reservationExpiryHours() != null && (req.reservationExpiryHours() == 24 || req.reservationExpiryHours() == 48)) {
            event.setReservationExpiryHours(req.reservationExpiryHours());
        }
        return toEventResponse(eventRepository.save(event), true);
    }

    @Transactional(readOnly = true)
    public List<GuestResponse> listGuests(UUID userId, UUID eventId) {
        requireMemberAccess(eventId, userId);
        return memberRepository.findByEventIdAndRevokedAtIsNullOrderByCreatedAtDesc(eventId).stream()
                .map(EventService::toGuestResponse)
                .toList();
    }

    @Transactional
    public GuestResponse addGuest(UUID userId, UUID eventId, AddGuestRequest req) {
        requireAdminAccess(eventId, userId);
        String email = req.email().trim().toLowerCase();
        EventMemberEntity member = memberRepository.findByEventIdAndGuestEmailIgnoreCase(eventId, email)
                .orElseGet(EventMemberEntity::new);
        member.setEventId(eventId);
        member.setGuestName(req.name().trim());
        member.setGuestEmail(email);
        member.setGuestPhone(req.phone());
        member.setMemberRole(EventMemberEntity.MemberRole.GUEST);
        member.setSide(req.side() != null ? req.side() : EventMemberEntity.GuestSide.FRIENDS);
        member.setRsvpStatus(req.rsvpStatus() != null ? req.rsvpStatus() : EventMemberEntity.RsvpStatus.PENDING);
        member.setGroupLabel(req.groupLabel());
        member.setPlusOnes(req.plusOnes());
        member.setRevokedAt(null);

        userRepository.findByEmailIgnoreCaseAndDeletedAtIsNull(email)
                .ifPresent(u -> member.setUserId(u.getId()));

        return toGuestResponse(memberRepository.save(member));
    }

    @Transactional
    public GuestResponse updateGuestRsvp(UUID userId, UUID eventId, UUID guestId, EventMemberEntity.RsvpStatus status) {
        requireAdminAccess(eventId, userId);
        EventMemberEntity member = memberRepository.findByIdAndEventId(guestId, eventId)
                .orElseThrow(() -> ApiException.notFound("Guest not found."));
        member.setRsvpStatus(status);
        return toGuestResponse(memberRepository.save(member));
    }

    @Transactional
    public void revokeGuest(UUID userId, UUID eventId, UUID guestId) {
        requireAdminAccess(eventId, userId);
        EventMemberEntity member = memberRepository.findByIdAndEventId(guestId, eventId)
                .orElseThrow(() -> ApiException.notFound("Guest not found."));
        member.setRevokedAt(Instant.now());
        memberRepository.save(member);
        auditService.record(userId, eventId, "GUEST_REVOKED", "EVENT_MEMBER", guestId, member.getGuestEmail());
    }

    @Transactional
    public InvitationResponse createInvitation(UUID userId, UUID eventId, CreateInvitationRequest req) {
        WeddingEventEntity event = requireAdminAccess(eventId, userId);
        String rawToken = jwtService.generateOpaqueToken();
        GuestInvitationEntity inv = new GuestInvitationEntity();
        inv.setEventId(eventId);
        inv.setCreatedByUserId(userId);
        inv.setInviteeEmail(req.inviteeEmail() != null ? req.inviteeEmail().trim().toLowerCase() : null);
        inv.setInviteeName(req.inviteeName());
        inv.setTokenHash(jwtService.sha256(rawToken));
        int days = req.validDays() != null ? req.validDays() : 30;
        inv.setExpiresAt(Instant.now().plus(days, ChronoUnit.DAYS));
        inv = invitationRepository.save(inv);

        return new InvitationResponse(
                inv.getId(),
                event.getId(),
                event.getTitle(),
                inv.getInviteeEmail(),
                inv.getInviteeName(),
                inv.getStatus(),
                inv.getExpiresAt(),
                rawToken
        );
    }

    @Transactional(readOnly = true)
    public InvitationResponse previewInvitation(String rawToken) {
        GuestInvitationEntity inv = invitationRepository.findByTokenHash(jwtService.sha256(rawToken))
                .orElseThrow(() -> ApiException.notFound("Invitation link is invalid."));
        if (!inv.isRedeemable()) {
            throw ApiException.badRequest("INVITATION_EXPIRED", "This invitation has expired or been revoked.");
        }
        WeddingEventEntity event = eventRepository.findByIdAndDeletedAtIsNull(inv.getEventId())
                .orElseThrow(() -> ApiException.notFound("Event not found."));
        return new InvitationResponse(
                inv.getId(),
                event.getId(),
                event.getTitle(),
                inv.getInviteeEmail(),
                inv.getInviteeName(),
                inv.getStatus(),
                inv.getExpiresAt(),
                null
        );
    }

    @Transactional
    public EventResponse acceptInvitation(UUID userId, String rawToken) {
        GuestInvitationEntity inv = invitationRepository.findByTokenHash(jwtService.sha256(rawToken))
                .orElseThrow(() -> ApiException.notFound("Invitation link is invalid."));
        if (!inv.isRedeemable()) {
            throw ApiException.badRequest("INVITATION_EXPIRED", "This invitation has expired or been revoked.");
        }
        WeddingEventEntity event = eventRepository.findByIdAndDeletedAtIsNull(inv.getEventId())
                .orElseThrow(() -> ApiException.notFound("Event not found."));
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));

        EventMemberEntity member = memberRepository.findByEventIdAndGuestEmailIgnoreCase(event.getId(), user.getEmail())
                .orElseGet(EventMemberEntity::new);
        member.setEventId(event.getId());
        member.setUserId(userId);
        member.setGuestName(user.getFullName());
        member.setGuestEmail(user.getEmail());
        member.setMemberRole(EventMemberEntity.MemberRole.GUEST);
        member.setRsvpStatus(EventMemberEntity.RsvpStatus.CONFIRMED);
        member.setRevokedAt(null);
        memberRepository.save(member);

        inv.setStatus(GuestInvitationEntity.InvitationStatus.ACCEPTED);
        inv.setAcceptedByUserId(userId);
        inv.setAcceptedAt(Instant.now());
        invitationRepository.save(inv);

        return toEventResponse(event, isEventAdmin(event, userId));
    }

    @Transactional
    public void revokeInvitation(UUID userId, UUID eventId, UUID inviteId) {
        requireAdminAccess(eventId, userId);
        GuestInvitationEntity inv = invitationRepository.findById(inviteId)
                .filter(i -> i.getEventId().equals(eventId))
                .orElseThrow(() -> ApiException.notFound("Invitation not found."));
        inv.setStatus(GuestInvitationEntity.InvitationStatus.REVOKED);
        invitationRepository.save(inv);
    }

    public WeddingEventEntity requireMemberAccess(UUID eventId, UUID userId) {
        WeddingEventEntity event = eventRepository.findByIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> ApiException.notFound("Wedding event not found."));
        if (event.getOwnerUserId().equals(userId)) return event;
        memberRepository.findByEventIdAndUserIdAndRevokedAtIsNull(eventId, userId)
                .orElseThrow(() -> ApiException.forbidden("You are not a member of this wedding event."));
        return event;
    }

    public WeddingEventEntity requireAdminAccess(UUID eventId, UUID userId) {
        WeddingEventEntity event = eventRepository.findByIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> ApiException.notFound("Wedding event not found."));
        if (isEventAdmin(event, userId)) return event;
        throw ApiException.forbidden("Only the wedding couple or organizers can perform this action.");
    }

    public boolean isEventAdmin(WeddingEventEntity event, UUID userId) {
        if (event.getOwnerUserId().equals(userId)) return true;
        return memberRepository.findByEventIdAndUserIdAndRevokedAtIsNull(event.getId(), userId)
                .map(EventMemberEntity::isAdminMember)
                .orElse(false);
    }

    private String generateUniqueInviteCode(String p1, String p2) {
        String clean1 = p1.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        String clean2 = p2.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        return (clean1.isEmpty() ? "WED" : clean1.substring(0, Math.min(6, clean1.length())))
                + "-" + (clean2.isEmpty() ? "DLY" : clean2.substring(0, Math.min(6, clean2.length())))
                + "-" + suffix;
    }

    private static EventResponse toEventResponse(WeddingEventEntity e, boolean isAdmin) {
        return new EventResponse(
                e.getId(), e.getOwnerUserId(), e.getTitle(), e.getPartnerOne(), e.getPartnerTwo(),
                e.getEventDate(), e.getVenue(), e.getCity(), e.getWelcomeNote(), e.getCoverImageUrl(),
                e.getInviteCode(), e.isRegistryEnabled(), e.getReservationExpiryHours(), isAdmin
        );
    }

    private static GuestResponse toGuestResponse(EventMemberEntity m) {
        return new GuestResponse(
                m.getId(), m.getEventId(), m.getGuestName(), m.getGuestEmail(), m.getGuestPhone(),
                m.getMemberRole(), m.getSide(), m.getRsvpStatus(), m.getGroupLabel(), m.getPlusOnes()
        );
    }
}
