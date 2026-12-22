package com.weddly.event.dto;

import com.weddly.event.entity.EventMemberEntity;
import com.weddly.event.entity.GuestInvitationEntity;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.UUID;

public final class EventDtos {
    private EventDtos() {}

    public record CreateEventRequest(
            @NotBlank @Size(max = 180) String title,
            @NotBlank @Size(max = 80) String partnerOne,
            @NotBlank @Size(max = 80) String partnerTwo,
            @NotNull Instant eventDate,
            @NotBlank @Size(max = 200) String venue,
            @NotBlank @Size(max = 120) String city,
            @Size(max = 2000) String welcomeNote,
            String coverImageUrl,
            Integer reservationExpiryHours
    ) {}

    public record UpdateEventRequest(
            @NotBlank @Size(max = 180) String title,
            @NotBlank @Size(max = 80) String partnerOne,
            @NotBlank @Size(max = 80) String partnerTwo,
            @NotNull Instant eventDate,
            @NotBlank @Size(max = 200) String venue,
            @NotBlank @Size(max = 120) String city,
            @Size(max = 2000) String welcomeNote,
            String coverImageUrl,
            Boolean registryEnabled,
            Integer reservationExpiryHours
    ) {}

    public record EventResponse(
            UUID id,
            UUID ownerUserId,
            String title,
            String partnerOne,
            String partnerTwo,
            Instant eventDate,
            String venue,
            String city,
            String welcomeNote,
            String coverImageUrl,
            String inviteCode,
            boolean registryEnabled,
            int reservationExpiryHours,
            boolean isAdmin
    ) {}

    public record AddGuestRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Email @Size(max = 180) String email,
            @Size(max = 30) String phone,
            EventMemberEntity.GuestSide side,
            EventMemberEntity.RsvpStatus rsvpStatus,
            @Size(max = 80) String groupLabel,
            @Min(0) @Max(10) int plusOnes
    ) {}

    public record UpdateRsvpRequest(@NotNull EventMemberEntity.RsvpStatus rsvpStatus) {}

    public record GuestResponse(
            UUID id,
            UUID eventId,
            String name,
            String email,
            String phone,
            EventMemberEntity.MemberRole memberRole,
            EventMemberEntity.GuestSide side,
            EventMemberEntity.RsvpStatus rsvpStatus,
            String groupLabel,
            int plusOnes
    ) {}

    public record CreateInvitationRequest(
            @Email @Size(max = 180) String inviteeEmail,
            @Size(max = 120) String inviteeName,
            @Min(1) @Max(90) Integer validDays
    ) {}

    public record InvitationResponse(
            UUID id,
            UUID eventId,
            String eventTitle,
            String inviteeEmail,
            String inviteeName,
            GuestInvitationEntity.InvitationStatus status,
            Instant expiresAt,
            String token
    ) {}
}
