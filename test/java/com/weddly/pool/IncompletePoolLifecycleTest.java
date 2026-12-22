package com.weddly.pool;

import com.weddly.auth.dto.AuthDtos.*;
import com.weddly.auth.entity.Role;
import com.weddly.auth.service.AuthService;
import com.weddly.common.ApiException;
import com.weddly.event.dto.EventDtos.*;
import com.weddly.event.service.EventService;
import com.weddly.gift.dto.GiftDtos.*;
import com.weddly.gift.entity.GiftEnums.*;
import com.weddly.gift.repository.GiftRepository;
import com.weddly.gift.service.GiftService;
import com.weddly.payment.entity.PaymentTransactionEntity.Provider;
import com.weddly.payment.service.PaymentService;
import com.weddly.pool.entity.GiftContributionEntity.ReallocationConsentStatus;
import com.weddly.pool.entity.GiftPoolEntity.FinancialPrivacyMode;
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import com.weddly.pool.entity.PoolRefundEntity.RefundStatus;
import com.weddly.pool.repository.GiftPoolRepository;
import com.weddly.pool.service.PoolService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class IncompletePoolLifecycleTest {

    @Autowired private AuthService authService;
    @Autowired private EventService eventService;
    @Autowired private GiftService giftService;
    @Autowired private PoolService poolService;
    @Autowired private PaymentService paymentService;
    @Autowired private GiftPoolRepository poolRepository;
    @Autowired private GiftRepository giftRepository;

    @Value("${weddly.payments.razorpay-webhook-secret}")
    private String webhookSecret;

    @Test
    void handlesExpiredIncompletePoolDecisionsAndRefundGiftLocking() {
        var couple = authService.register(new RegisterRequest(
                "Aarav Inc", "aarav.inc@weddly.in", "Pass12345", null, Role.COUPLE
        ));
        var guest = authService.register(new RegisterRequest(
                "Kabir Inc", "kabir.inc@weddly.in", "Pass12345", null, Role.GUEST
        ));
        var event = eventService.createEvent(couple.user().id(), new CreateEventRequest(
                "Aarav & Meera", "Aarav", "Meera",
                Instant.now().plus(40, ChronoUnit.DAYS), "Palace", "Udaipur", "Welcome", null, 48
        ));
        var inv = eventService.createInvitation(couple.user().id(), event.id(), new CreateInvitationRequest(null, "Kabir", 7));
        eventService.acceptInvitation(guest.user().id(), inv.token());

        var giftA = giftService.addGift(couple.user().id(), event.id(), new CreateGiftRequest(
                "Espresso Machine", "Coffee", new BigDecimal("50000.00"),
                GiftCategory.APPLIANCES, GiftPriority.MUST_HAVE, 1, "Store", null, List.of(), false, null
        ));
        var giftB = giftService.addGift(couple.user().id(), event.id(), new CreateGiftRequest(
                "Dutch Oven", "Kitchen", new BigDecimal("20000.00"),
                GiftCategory.KITCHEN, GiftPriority.PREFERRED, 1, "Store", null, List.of(), false, null
        ));

        var pool = poolService.createPool(
                couple.user().id(), giftA.id(), "Coffee Pool", "Split",
                new BigDecimal("50000.00"), SplitMode.CUSTOM, 4,
                Instant.now().plus(5, ChronoUnit.DAYS), FinancialPrivacyMode.HIDE_ALL, "idem-inc-pool"
        );

        var c1 = poolService.createContributionPledge(
                guest.user().id(), pool.getId(), new BigDecimal("15000.00"),
                SplitMode.CUSTOM, false, "For coffee", "idem-inc-c1"
        );
        var order = paymentService.createOrder(guest.user().id(), c1.getId(), Provider.RAZORPAY, "idem-inc-order");
        String sig = PaymentService.hmacSha256(order.getProviderOrderId() + "|pay_inc_1", webhookSecret);
        paymentService.verifySignature(guest.user().id(), order.getProviderOrderId(), "pay_inc_1", sig);

        // Expire deadline -> scheduler transitions to FUNDING_INCOMPLETE
        var savedPool = poolRepository.findById(pool.getId()).orElseThrow();
        savedPool.setDeadline(Instant.now().minus(1, ChronoUnit.HOURS));
        poolRepository.save(savedPool);

        poolService.processPoolDeadlinesAndReminders();

        var incompletePool = poolRepository.findById(pool.getId()).orElseThrow();
        assertThat(incompletePool.getStatus()).isEqualTo(PoolStatus.FUNDING_INCOMPLETE);

        // Cannot contribute or mark incomplete pool as purchased
        assertThatThrownBy(() -> poolService.createContributionPledge(
                guest.user().id(), pool.getId(), new BigDecimal("5000.00"),
                SplitMode.ANY_AMOUNT, false, null, "idem-inc-blocked"
        )).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> poolService.markPoolPurchased(couple.user().id(), pool.getId()))
                .isInstanceOf(ApiException.class);

        // Decision B: Extend deadline -> DEADLINE_EXTENDED
        var extended = poolService.extendDeadline(couple.user().id(), pool.getId(), Instant.now().plus(10, ChronoUnit.DAYS));
        assertThat(extended.status()).isEqualTo(PoolStatus.DEADLINE_EXTENDED);

        // Decision C: Propose alternative gift -> ALTERNATIVE_GIFT_PENDING + consent
        var alt = poolService.selectAlternativeGift(couple.user().id(), pool.getId(), giftB.id());
        assertThat(alt.status()).isEqualTo(PoolStatus.ALTERNATIVE_GIFT_PENDING);
        var consented = poolService.respondToReallocationConsent(guest.user().id(), c1.getId(), true);
        assertThat(consented.getReallocationConsentStatus()).isEqualTo(ReallocationConsentStatus.CONSENTED);

        // Decision D: Cancel & initiate refunds -> REFUND_PROCESSING keeps giftA locked until refund completes
        var refunding = poolService.cancelAndInitiateRefunds(couple.user().id(), pool.getId());
        assertThat(refunding.status()).isEqualTo(PoolStatus.REFUND_PROCESSING);
        assertThat(giftRepository.findById(giftA.id()).orElseThrow().getStatus()).isEqualTo(GiftStatus.POOL_OPEN);

        var refunds = poolService.listRefundsForPool(couple.user().id(), pool.getId());
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0).getRefundableAmount()).isEqualByComparingTo("15000.00");

        // Completing the refund transitions pool to CANCELLED and releases giftA to AVAILABLE
        poolService.updateRefundStatus(couple.user().id(), refunds.get(0).getId(), RefundStatus.COMPLETED, "rfnd_123", null);
        assertThat(poolRepository.findById(pool.getId()).orElseThrow().getStatus()).isEqualTo(PoolStatus.CANCELLED);
        assertThat(giftRepository.findById(giftA.id()).orElseThrow().getStatus()).isEqualTo(GiftStatus.AVAILABLE);

        // Decision A on a fresh pool: Organizer completes remaining amount -> FULLY_FUNDED
        var pool2 = poolService.createPool(
                couple.user().id(), giftB.id(), "Dutch Oven Pool", "Split",
                new BigDecimal("20000.00"), SplitMode.CUSTOM, 2,
                Instant.now().plus(5, ChronoUnit.DAYS), FinancialPrivacyMode.HIDE_ALL, "idem-inc-pool2"
        );
        var completedByOrg = poolService.completeRemainingAmount(couple.user().id(), pool2.getId(), "idem-topup-1");
        assertThat(completedByOrg.status()).isEqualTo(PoolStatus.FULLY_FUNDED);
        assertThat(completedByOrg.organizerTopUpAmount()).isEqualByComparingTo("20000.00");
        assertThat(giftRepository.findById(giftB.id()).orElseThrow().getStatus()).isEqualTo(GiftStatus.FULLY_FUNDED);
    }
}
