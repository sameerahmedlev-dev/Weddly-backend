package com.weddly.event;

import com.weddly.auth.dto.AuthDtos.RegisterRequest;
import com.weddly.auth.entity.Role;
import com.weddly.auth.service.AuthService;
import com.weddly.common.ApiException;
import com.weddly.event.dto.EventDtos.CreateEventRequest;
import com.weddly.event.entity.EventMemberEntity.ApprovalStatus;
import com.weddly.event.entity.EventMemberEntity.GuestSide;
import com.weddly.event.entity.WeddingEventEntity.InvitationAccessMode;
import com.weddly.event.entity.WeddingEventEntity.RegistrationStatus;
import com.weddly.event.repository.WeddingEventRepository;
import com.weddly.event.service.EventService;
import com.weddly.event.service.GuestRegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GuestSelfRegistrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private EventService eventService;
    @Autowired private GuestRegistrationService registrationService;
    @Autowired private WeddingEventRepository eventRepository;

    private static String extractTokenFromUrl(String url) {
        return url.substring(url.lastIndexOf('/') + 1);
    }

    @Test
    void openApprovalInviteCodeDuplicateExpiryRevokedAndMultiEventFlows() throws Exception {
        var host1 = authService.register(new RegisterRequest(
                "Aarav Host", "aarav.selfreg@weddly.in", "Pass12345", "+919811100001", Role.COUPLE
        ));
        var host2 = authService.register(new RegisterRequest(
                "Rohan Host", "rohan.selfreg@weddly.in", "Pass12345", "+919811100002", Role.COUPLE
        ));

        var event1 = eventService.createEvent(host1.user().id(), new CreateEventRequest(
                "Aarav & Meera", "Aarav", "Meera",
                Instant.now().plus(30, ChronoUnit.DAYS), "Palace", "Udaipur", "Welcome!", null, 48
        ));
        var event2 = eventService.createEvent(host2.user().id(), new CreateEventRequest(
                "Rohan & Kavya", "Rohan", "Kavya",
                Instant.now().plus(45, ChronoUnit.DAYS), "Taj", "Mumbai", "Cheers!", null, 48
        ));

        var settings1 = registrationService.getInvitationSettings(host1.user().id(), event1.id());
        String token1 = extractTokenFromUrl(settings1.invitationUrl());

        // Responsive web landing page renders cleanly
        mockMvc.perform(get("/invite/" + token1))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Aarav &amp; Meera")));

        // 1. Open registration with real OTP verification
        String otp1 = registrationService.requestRegistrationOtp(token1, "+919820199901", null, "idem-otp-1");
        assertThat(otp1).hasSize(6);

        // Wrong OTP is rejected
        assertThatThrownBy(() -> registrationService.completeSelfRegistration(
                token1, "Kabir", "+919820199901", null, "000000", null, GuestSide.FRIENDS, 0
        )).isInstanceOf(ApiException.class);

        // Valid OTP succeeds
        var reg1 = registrationService.completeSelfRegistration(
                token1, "Kabir", "+919820199901", null, otp1, null, GuestSide.FRIENDS, 1
        );
        assertThat(reg1.approvalStatus()).isEqualTo(ApprovalStatus.APPROVED);

        // Duplicate registration for same event is blocked
        assertThatThrownBy(() -> registrationService.requestRegistrationOtp(token1, "+919820199901", null, "idem-otp-dup"))
                .isInstanceOf(ApiException.class);

        // 2. Same user (same mobile number) joins Event 2 under INVITATION_CODE mode
        var settings2 = registrationService.getInvitationSettings(host2.user().id(), event2.id());
        String token2 = extractTokenFromUrl(settings2.invitationUrl());
        registrationService.updateInvitationSettings(
                host2.user().id(), event2.id(), InvitationAccessMode.INVITATION_CODE, RegistrationStatus.ACTIVE
        );

        // Wrong invite code rejected
        assertThatThrownBy(() -> registrationService.requestRegistrationOtp(token2, "+919820199901", "WRONG-CODE", "idem-otp-badcode"))
                .isInstanceOf(ApiException.class);

        String otp2 = registrationService.requestRegistrationOtp(token2, "+919820199901", event2.inviteCode(), "idem-otp-2");
        var reg2 = registrationService.completeSelfRegistration(
                token2, "Kabir", "+919820199901", null, otp2, event2.inviteCode(), GuestSide.GROOM, 0
        );
        assertThat(reg2.approvalStatus()).isEqualTo(ApprovalStatus.APPROVED);

        // Multi-event access: revoking Kabir from Event 1 preserves Kabir's access to Event 2
        eventService.revokeGuest(host1.user().id(), event1.id(), reg1.memberId());
        var kabirEvents = eventService.listAccessibleEvents(
                eventService.listGuests(host2.user().id(), event2.id()).stream()
                        .filter(g -> g.id().equals(reg2.memberId())).findFirst().map(g -> reg2.memberId()).orElse(null)
        );
        // Verify via dashboard that Kabir is removed from Event 1 and still approved in Event 2
        var dash1 = registrationService.getGuestDashboard(host1.user().id(), event1.id(), null, null, null, PageRequest.of(0, 10));
        var dash2 = registrationService.getGuestDashboard(host2.user().id(), event2.id(), null, null, null, PageRequest.of(0, 10));
        assertThat(dash1.guests().getContent().stream().noneMatch(g -> g.id().equals(reg1.memberId()))).isTrue();
        assertThat(dash2.guests().getContent().stream().anyMatch(g -> g.id().equals(reg2.memberId()))).isTrue();

        // 3. Approval-based registration
        registrationService.updateInvitationSettings(
                host1.user().id(), event1.id(), InvitationAccessMode.APPROVAL_REQUIRED, RegistrationStatus.ACTIVE
        );
        String otp3 = registrationService.requestRegistrationOtp(token1, "+919820199902", null, "idem-otp-3");
        var reg3 = registrationService.completeSelfRegistration(
                token1, "Rhea", "+919820199902", "rhea.reg@weddly.in", otp3, null, GuestSide.BRIDE, 0
        );
        assertThat(reg3.approvalStatus()).isEqualTo(ApprovalStatus.PENDING_APPROVAL);

        var approved = registrationService.updateApproval(host1.user().id(), event1.id(), reg3.memberId(), true);
        assertThat(approved.getApprovalStatus()).isEqualTo(ApprovalStatus.APPROVED);

        // 4. Regenerated link invalidates old token; paused/disabled/expired links block registration
        registrationService.regenerateInvitationLink(host1.user().id(), event1.id());
        assertThatThrownBy(() -> registrationService.getPublicInvitation(token1))
                .isInstanceOf(ApiException.class);

        var newSettings = registrationService.getInvitationSettings(host1.user().id(), event1.id());
        String newToken = extractTokenFromUrl(newSettings.invitationUrl());
        registrationService.updateInvitationSettings(host1.user().id(), event1.id(), null, RegistrationStatus.PAUSED);
        assertThatThrownBy(() -> registrationService.requestRegistrationOtp(newToken, "+919820199903", null, "idem-otp-paused"))
                .isInstanceOf(ApiException.class);

        // Expired link check
        var evtEntity = eventRepository.findById(event1.id()).orElseThrow();
        evtEntity.setRegistrationStatus(RegistrationStatus.ACTIVE);
        evtEntity.setPublicInviteExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        eventRepository.save(evtEntity);
        assertThatThrownBy(() -> registrationService.getPublicInvitation(newToken))
                .isInstanceOf(ApiException.class);
    }
}
