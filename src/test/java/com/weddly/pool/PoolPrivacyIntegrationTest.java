package com.weddly.pool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.weddly.auth.dto.AuthDtos.*;
import com.weddly.auth.entity.Role;
import com.weddly.auth.service.AuthService;
import com.weddly.event.dto.EventDtos.*;
import com.weddly.event.service.EventService;
import com.weddly.gift.dto.GiftDtos.*;
import com.weddly.gift.entity.GiftEnums.*;
import com.weddly.gift.service.GiftService;
import com.weddly.payment.entity.PaymentTransactionEntity.Provider;
import com.weddly.payment.service.PaymentService;
import com.weddly.pool.controller.PoolController.UpdatePrivacyRequest;
import com.weddly.pool.entity.GiftPoolEntity.FinancialPrivacyMode;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import com.weddly.pool.service.PoolService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PoolPrivacyIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AuthService authService;
    @Autowired private EventService eventService;
    @Autowired private GiftService giftService;
    @Autowired private PoolService poolService;
    @Autowired private PaymentService paymentService;

    @Value("${weddly.payments.razorpay-webhook-secret}")
    private String webhookSecret;

    @Test
    void enforcesFinancialPrivacyDtosAndOrganizerControls() throws Exception {
        var couple = authService.register(new RegisterRequest(
                "Meera Host", "meera.priv@weddly.in", "Pass12345", null, Role.COUPLE
        ));
        var guest1 = authService.register(new RegisterRequest(
                "Kabir Guest", "kabir.priv@weddly.in", "Pass12345", null, Role.GUEST
        ));
        var guest2 = authService.register(new RegisterRequest(
                "Rhea Guest", "rhea.priv@weddly.in", "Pass12345", null, Role.GUEST
        ));

        var event = eventService.createEvent(couple.user().id(), new CreateEventRequest(
                "Meera & Aarav", "Meera", "Aarav",
                Instant.now().plus(30, ChronoUnit.DAYS), "Palace", "Udaipur", "Welcome", null, 48
        ));
        var inv1 = eventService.createInvitation(couple.user().id(), event.id(), new CreateInvitationRequest(null, "Kabir", 7));
        var inv2 = eventService.createInvitation(couple.user().id(), event.id(), new CreateInvitationRequest(null, "Rhea", 7));
        eventService.acceptInvitation(guest1.user().id(), inv1.token());
        eventService.acceptInvitation(guest2.user().id(), inv2.token());

        var gift = giftService.addGift(couple.user().id(), event.id(), new CreateGiftRequest(
                "Espresso Machine", "Coffee", new BigDecimal("50000.00"),
                GiftCategory.APPLIANCES, GiftPriority.MUST_HAVE, 1, "Store", null, List.of(), false, null
        ));

        var pool = poolService.createPool(
                couple.user().id(), gift.id(), "Coffee Pool", "Let's gift together",
                new BigDecimal("50000.00"), SplitMode.CUSTOM, 4,
                Instant.now().plus(20, ChronoUnit.DAYS), FinancialPrivacyMode.HIDE_ALL, "idem-priv-pool"
        );

        var c1 = poolService.createContributionPledge(
                guest1.user().id(), pool.getId(), new BigDecimal("15000.00"),
                SplitMode.CUSTOM, false, "Congrats!", "idem-priv-c1"
        );
        var order = paymentService.createOrder(guest1.user().id(), c1.getId(), Provider.RAZORPAY, "idem-priv-order");
        String sig = PaymentService.hmacSha256(order.getProviderOrderId() + "|pay_priv_1", webhookSecret);
        paymentService.verifySignature(guest1.user().id(), order.getProviderOrderId(), "pay_priv_1", sig);

        // 1. HIDE_ALL (default): Guest 2 cannot see targetAmount, collectedAmount, remainingAmount, or progressPercentage
        mockMvc.perform(get("/api/v1/events/" + event.id() + "/pools")
                        .header("Authorization", "Bearer " + guest2.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("Coffee Pool"))
                .andExpect(jsonPath("$.data[0].contributorCount").value(1))
                .andExpect(jsonPath("$.data[0].targetAmount").doesNotExist())
                .andExpect(jsonPath("$.data[0].collectedAmount").doesNotExist())
                .andExpect(jsonPath("$.data[0].remainingAmount").doesNotExist())
                .andExpect(jsonPath("$.data[0].progressPercentage").doesNotExist());

        // Guest 2 cannot see Guest 1's contribution amount
        mockMvc.perform(get("/api/v1/pools/" + pool.getId() + "/contributions")
                        .header("Authorization", "Bearer " + guest2.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].ownAmount").doesNotExist());

        // Guest 1 CAN see their own contribution amount
        mockMvc.perform(get("/api/v1/pools/" + pool.getId() + "/contributions")
                        .header("Authorization", "Bearer " + guest1.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].isOwnContribution").value(true))
                .andExpect(jsonPath("$.data[0].ownAmount").value(15000.00));

        // 2. Couple / Organizer sees full financial details
        mockMvc.perform(get("/api/v1/events/" + event.id() + "/pools")
                        .header("Authorization", "Bearer " + couple.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].targetAmount").value(50000.00))
                .andExpect(jsonPath("$.data[0].collectedAmount").value(15000.00))
                .andExpect(jsonPath("$.data[0].remainingAmount").value(35000.00))
                .andExpect(jsonPath("$.data[0].progressPercentage").value(30));

        // 3. Guest cannot change privacy setting
        mockMvc.perform(patch("/api/v1/pools/" + pool.getId() + "/privacy")
                        .header("Authorization", "Bearer " + guest2.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePrivacyRequest(FinancialPrivacyMode.SHOW_COLLECTED_AMOUNT))))
                .andExpect(status().isForbidden());

        // 4. Couple updates privacy to SHOW_PROGRESS -> guest sees progressPercentage but still not amounts
        mockMvc.perform(patch("/api/v1/pools/" + pool.getId() + "/privacy")
                        .header("Authorization", "Bearer " + couple.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePrivacyRequest(FinancialPrivacyMode.SHOW_PROGRESS))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/events/" + event.id() + "/pools")
                        .header("Authorization", "Bearer " + guest2.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].progressPercentage").value(30))
                .andExpect(jsonPath("$.data[0].collectedAmount").doesNotExist())
                .andExpect(jsonPath("$.data[0].targetAmount").doesNotExist());
    }
}
