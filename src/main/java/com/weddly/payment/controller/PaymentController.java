package com.weddly.payment.controller;

import com.weddly.common.ApiResponse;
import com.weddly.payment.entity.PaymentTransactionEntity;
import com.weddly.payment.entity.PaymentTransactionEntity.Provider;
import com.weddly.payment.service.PaymentService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    public record CreateOrderRequest(@NotNull UUID contributionId, Provider provider) {}
    public record VerifyPaymentRequest(
            @NotBlank String orderId,
            @NotBlank String paymentId,
            @NotBlank String signature
    ) {}

    @PostMapping("/orders")
    public ResponseEntity<ApiResponse<PaymentTransactionEntity>> createOrder(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(paymentService.createOrder(
                        user.userId(), request.contributionId(), request.provider(), idempotencyKey
                )));
    }

    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<PaymentTransactionEntity>> verify(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody VerifyPaymentRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Payment verified",
                paymentService.verifySignature(user.userId(), request.orderId(), request.paymentId(), request.signature())
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<PaymentTransactionEntity>>> myPayments(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.listMyPayments(user.userId())));
    }
}
