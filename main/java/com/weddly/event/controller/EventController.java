package com.weddly.event.controller;

import com.weddly.common.ApiResponse;
import com.weddly.event.dto.EventDtos.*;
import com.weddly.event.service.EventService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping("/events")
    public ResponseEntity<ApiResponse<List<EventResponse>>> listEvents(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(eventService.listAccessibleEvents(user.userId())));
    }

    @PostMapping("/events")
    public ResponseEntity<ApiResponse<EventResponse>> createEvent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateEventRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Wedding event created", eventService.createEvent(user.userId(), request)));
    }

    @PutMapping("/events/{eventId}")
    public ResponseEntity<ApiResponse<EventResponse>> updateEvent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody UpdateEventRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(eventService.updateEvent(user.userId(), eventId, request)));
    }

    @GetMapping("/events/{eventId}/guests")
    public ResponseEntity<ApiResponse<List<GuestResponse>>> listGuests(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(eventService.listGuests(user.userId(), eventId)));
    }

    @PostMapping("/events/{eventId}/guests")
    public ResponseEntity<ApiResponse<GuestResponse>> addGuest(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody AddGuestRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(eventService.addGuest(user.userId(), eventId, request)));
    }

    @PatchMapping("/events/{eventId}/guests/{guestId}")
    public ResponseEntity<ApiResponse<GuestResponse>> updateGuestRsvp(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID guestId,
            @Valid @RequestBody UpdateRsvpRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                eventService.updateGuestRsvp(user.userId(), eventId, guestId, request.rsvpStatus())
        ));
    }

    @DeleteMapping("/events/{eventId}/guests/{guestId}")
    public ResponseEntity<ApiResponse<Void>> revokeGuest(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID guestId
    ) {
        eventService.revokeGuest(user.userId(), eventId, guestId);
        return ResponseEntity.ok(ApiResponse.ok("Guest access revoked", null));
    }

    @PostMapping("/events/{eventId}/invitations")
    public ResponseEntity<ApiResponse<InvitationResponse>> createInvitation(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody CreateInvitationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(eventService.createInvitation(user.userId(), eventId, request)));
    }

    @GetMapping("/invitations/{token}")
    public ResponseEntity<ApiResponse<InvitationResponse>> previewInvitation(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.ok(eventService.previewInvitation(token)));
    }

    @PostMapping("/invitations/{token}/accept")
    public ResponseEntity<ApiResponse<EventResponse>> acceptInvitation(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable String token
    ) {
        return ResponseEntity.ok(ApiResponse.ok(eventService.acceptInvitation(user.userId(), token)));
    }

    @DeleteMapping("/events/{eventId}/invitations/{inviteId}")
    public ResponseEntity<ApiResponse<Void>> revokeInvitation(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID inviteId
    ) {
        eventService.revokeInvitation(user.userId(), eventId, inviteId);
        return ResponseEntity.ok(ApiResponse.ok("Invitation revoked", null));
    }
}
