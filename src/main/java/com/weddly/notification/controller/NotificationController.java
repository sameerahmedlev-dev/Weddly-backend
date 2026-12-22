package com.weddly.notification.controller;

import com.weddly.common.ApiResponse;
import com.weddly.notification.entity.DeviceTokenEntity;
import com.weddly.notification.entity.NotificationEntity;
import com.weddly.notification.service.NotificationService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public record RegisterDeviceRequest(
            @NotBlank String fcmToken,
            @NotNull DeviceTokenEntity.Platform platform
    ) {}

    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationEntity>>> list(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.listForUser(user.userId())));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<Void>> markRead(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id
    ) {
        notificationService.markRead(user.userId(), id);
        return ResponseEntity.ok(ApiResponse.ok("Marked as read", null));
    }

    @PostMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
        notificationService.markAllRead(user.userId());
        return ResponseEntity.ok(ApiResponse.ok("All notifications marked as read", null));
    }

    @PostMapping("/devices")
    public ResponseEntity<ApiResponse<Void>> registerDevice(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RegisterDeviceRequest request
    ) {
        notificationService.registerDeviceToken(user.userId(), request.fcmToken(), request.platform());
        return ResponseEntity.ok(ApiResponse.ok("Device registered", null));
    }
}
