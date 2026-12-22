package com.weddly;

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
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import com.weddly.pool.entity.GiftPoolEntity.SplitMode;
import com.weddly.pool.service.PoolService;
import com.weddly.reservation.entity.GiftReservationEntity.ReservationStatus;
import com.weddly.reservation.repository.GiftReservationRepository;
import com.weddly.reservation.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class WeddlyEndToEndAndConcurrencyTest {

    @Autowired private AuthService authService;
    @Autowired private EventService eventService;
    @Autowired private GiftService giftService;
    @Autowired private ReservationService reservationService;
    @Autowired private PoolService poolService;
    @Autowired private PaymentService paymentService;
    @Autowired private GiftRepository giftRepository;
    @Autowired private GiftReservationRepository reservationRepository;

    @Value("${weddly.payments.razorpay-webhook-secret}")
    private String webhookSecret;

    @Test
    void endToEndLifecycleConcurrencyExclusivityAndIdempotency() throws Exception {
        // 1. Couple registers and creates wedding event
        var couple = authService.register(new RegisterRequest(
                "Aarav Host", "aarav.e2e@weddly.in", "Pass12345", "+919800000001", Role.COUPLE
        ));
        UUID coupleId = couple.user().id();

        var event = eventService.createEvent(coupleId, new CreateEventRequest(
                "Aarav & Meera Wedding", "Aarav", "Meera",
                Instant.now().plus(30, ChronoUnit.DAYS), "Jagmandir Palace", "Udaipur",
                "Welcome!", null, 48
        ));

        // 2. Couple adds two gifts
        var gift1 = giftService.addGift(coupleId, event.id(), new CreateGiftRequest(
                "Espresso Machine", "Stainless steel", new BigDecimal("50000.00"),
                GiftCategory.APPLIANCES, GiftPriority.MUST_HAVE, 1, "Williams", "https://example.com/coffee",
                List.of(), false, null
        ));
        var gift2 = giftService.addGift(coupleId, event.id(), new CreateGiftRequest(
                "Smart TV", "4K OLED", new BigDecimal("60000.00"),
                GiftCategory.APPLIANCES, GiftPriority.PREFERRED, 1, "Sony", "https://example.com/tv",
                List.of(), false, null
        ));

        // 3. Couple invites two guests; non-member is blocked (IDOR protection)
        var guest1 = authService.register(new RegisterRequest(
                "Kabir Guest", "kabir.e2e@weddly.in", "Pass12345", null, Role.GUEST
        ));
        var guest2 = authService.register(new RegisterRequest(
                "Rhea Guest", "rhea.e2e@weddly.in", "Pass12345", null, Role.GUEST
        ));
        var outsider = authService.register(new RegisterRequest(
                "Outsider", "outsider.e2e@weddly.in", "Pass12345", null, Role.GUEST
        ));

        assertThatThrownBy(() -> giftService.listGifts(outsider.user().id(), event.id(), null, null, null, null, PageRequest.of(0, 10)))
                .isInstanceOf(ApiException.class);

        var inv1 = eventService.createInvitation(coupleId, event.id(), new CreateInvitationRequest(null, "Kabir", 7));
        var inv2 = eventService.createInvitation(coupleId, event.id(), new CreateInvitationRequest(null, "Rhea", 7));
        eventService.acceptInvitation(guest1.user().id(), inv1.token());
        eventService.acceptInvitation(guest2.user().id(), inv2.token());

        // 4. Concurrent reservation race condition: 2 threads try to reserve gift1 simultaneously
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger conflicts = new AtomicInteger(0);

        Callable<Void> task1 = () -> {
            startLatch.await();
            try {
                reservationService.reserveGift(guest1.user().id(), gift1.id(), 24, "Mine!", "idem-race-1");
                successes.incrementAndGet();
            } catch (Exception ex) {
                conflicts.incrementAndGet();
            }
            return null;
        };
        Callable<Void> task2 = () -> {
            startLatch.await();
            try {
                reservationService.reserveGift(guest2.user().id(), gift1.id(), 24, "No mine!", "idem-race-2");
                successes.incrementAndGet();
            } catch (Exception ex) {
                conflicts.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = executor.submit(task1);
        Future<Void> f2 = executor.submit(task2);
        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(1);

        // Mutual exclusivity: cannot create a group pool on reserved gift1
        assertThatThrownBy(() -> poolService.createPool(
                guest2.user().id(), gift1.id(), "Pool", "Desc",
                new BigDecimal("50000"), SplitMode.CUSTOM, 2, null, "idem-pool-fail"
        )).isInstanceOf(ApiException.class);

        // 5. Reservation expiry releases gift1 back to AVAILABLE
        var activeRes = reservationRepository.findByGiftIdAndStatus(gift1.id(), ReservationStatus.ACTIVE).orElseThrow();
        activeRes.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        reservationRepository.save(activeRes);

        reservationService.expireOverdueReservations();
        var reloadedGift1 = giftRepository.findById(gift1.id()).orElseThrow();
        assertThat(reloadedGift1.getStatus()).isEqualTo(GiftStatus.AVAILABLE);

        // 6. Group pool + contributions + payment signature verification + target cap
        var pool = poolService.createPool(
                guest1.user().id(), gift2.id(), "Smart TV Pool", "Together!",
                new BigDecimal("60000.00"), SplitMode.CUSTOM, 3,
                Instant.now().plus(20, ChronoUnit.DAYS), "idem-pool-tv"
        );
        // Mutual exclusivity: cannot reserve gift2 while pool is open
        assertThatThrownBy(() -> reservationService.reserveGift(guest2.user().id(), gift2.id(), 48, null, "idem-res-fail"))
                .isInstanceOf(ApiException.class);

        var c1 = poolService.createContributionPledge(
                guest1.user().id(), pool.getId(), new BigDecimal("60000.00"),
                SplitMode.CUSTOM, true, "Enjoy!", "idem-contrib-1"
        );
        // Idempotency check
        var c1Repeat = poolService.createContributionPledge(
                guest1.user().id(), pool.getId(), new BigDecimal("60000.00"),
                SplitMode.CUSTOM, true, "Enjoy!", "idem-contrib-1"
        );
        assertThat(c1Repeat.getId()).isEqualTo(c1.getId());

        // Payment order + HMAC verification transitions pool and gift to FULLY_FUNDED
        var order = paymentService.createOrder(guest1.user().id(), c1.getId(), Provider.RAZORPAY, "idem-order-1");
        String sig = PaymentService.hmacSha256(order.getProviderOrderId() + "|pay_test_123", webhookSecret);
        paymentService.verifySignature(guest1.user().id(), order.getProviderOrderId(), "pay_test_123", sig);

        var fundedGift2 = giftRepository.findById(gift2.id()).orElseThrow();
        assertThat(fundedGift2.getStatus()).isEqualTo(GiftStatus.FULLY_FUNDED);

        // Further contributions blocked once fully funded
        assertThatThrownBy(() -> poolService.createContributionPledge(
                guest2.user().id(), pool.getId(), new BigDecimal("1000.00"),
                SplitMode.ANY_AMOUNT, false, "Late", "idem-contrib-late"
        )).isInstanceOf(ApiException.class);

        // Verify pool status is FULLY_FUNDED
        var updatedPool = poolService.listPoolsForEvent(coupleId, event.id()).stream()
                .filter(p -> p.getId().equals(pool.getId())).findFirst().orElseThrow();
        assertThat(updatedPool.getStatus()).isEqualTo(PoolStatus.FULLY_FUNDED);
    }
}
