package com.weddly.event.controller;

import com.weddly.common.ApiResponse;
import com.weddly.event.entity.EventMemberEntity;
import com.weddly.event.entity.EventMemberEntity.ApprovalStatus;
import com.weddly.event.entity.EventMemberEntity.GuestSide;
import com.weddly.event.entity.EventMemberEntity.RsvpStatus;
import com.weddly.event.entity.WeddingEventEntity.InvitationAccessMode;
import com.weddly.event.entity.WeddingEventEntity.RegistrationStatus;
import com.weddly.event.service.GuestRegistrationService;
import com.weddly.event.service.GuestRegistrationService.*;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class GuestRegistrationController {

    private final GuestRegistrationService registrationService;

    public GuestRegistrationController(GuestRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    public record UpdateInvitationSettingsRequest(
            InvitationAccessMode accessMode,
            RegistrationStatus registrationStatus
    ) {}

    public record RequestOtpRequest(
            @NotBlank @Size(min = 8, max = 20) String phone,
            String inviteCode
    ) {}

    public record SelfRegisterRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Size(min = 8, max = 20) String phone,
            @Email @Size(max = 180) String email,
            @NotBlank @Size(min = 4, max = 10) String otpCode,
            String inviteCode,
            GuestSide side,
            @Min(0) @Max(10) int plusOnes
    ) {}

    // --- Host Invitation Settings ---

    @GetMapping("/events/{eventId}/invitation-settings")
    public ResponseEntity<ApiResponse<InvitationSettingsResponse>> getSettings(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(registrationService.getInvitationSettings(user.userId(), eventId)));
    }

    @PatchMapping("/events/{eventId}/invitation-settings")
    public ResponseEntity<ApiResponse<InvitationSettingsResponse>> updateSettings(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody UpdateInvitationSettingsRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Invitation settings updated",
                registrationService.updateInvitationSettings(
                        user.userId(), eventId, request.accessMode(), request.registrationStatus()
                )
        ));
    }

    @PostMapping("/events/{eventId}/invitation-settings/regenerate")
    public ResponseEntity<ApiResponse<InvitationSettingsResponse>> regenerate(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Invitation link regenerated",
                registrationService.regenerateInvitationLink(user.userId(), eventId)
        ));
    }

    // --- Host Guest Dashboard & Approvals ---

    @GetMapping("/events/{eventId}/guests/dashboard")
    public ResponseEntity<ApiResponse<GuestDashboardResponse>> dashboard(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @RequestParam(required = false) ApprovalStatus approvalStatus,
            @RequestParam(required = false) RsvpStatus rsvpStatus,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 25) Pageable pageable
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                registrationService.getGuestDashboard(user.userId(), eventId, approvalStatus, rsvpStatus, search, pageable)
        ));
    }

    @PostMapping("/events/{eventId}/guests/{guestId}/approve")
    public ResponseEntity<ApiResponse<EventMemberEntity>> approve(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID guestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Guest approved",
                registrationService.updateApproval(user.userId(), eventId, guestId, true)
        ));
    }

    @PostMapping("/events/{eventId}/guests/{guestId}/reject")
    public ResponseEntity<ApiResponse<EventMemberEntity>> reject(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID guestId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Guest declined",
                registrationService.updateApproval(user.userId(), eventId, guestId, false)
        ));
    }

    // --- Public Invitation & Self-Registration (No Auth Required) ---

    @GetMapping("/public/invitations/{token}")
    public ResponseEntity<ApiResponse<PublicInvitationView>> viewInvitation(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.ok(registrationService.getPublicInvitation(token)));
    }

    @PostMapping("/public/invitations/{token}/otp/request")
    public ResponseEntity<ApiResponse<Void>> requestOtp(
            @PathVariable String token,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody RequestOtpRequest request
    ) {
        registrationService.requestRegistrationOtp(token, request.phone(), request.inviteCode(), idempotencyKey);
        return ResponseEntity.ok(ApiResponse.ok("Verification OTP dispatched to your mobile number.", null));
    }

    @PostMapping("/public/invitations/{token}/register")
    public ResponseEntity<ApiResponse<SelfRegistrationResult>> selfRegister(
            @PathVariable String token,
            @Valid @RequestBody SelfRegisterRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(registrationService.completeSelfRegistration(
                        token,
                        request.fullName(),
                        request.phone(),
                        request.email(),
                        request.otpCode(),
                        request.inviteCode(),
                        request.side(),
                        request.plusOnes()
                )));
    }
}
