package com.weddly.gift.controller;

import com.weddly.common.ApiResponse;
import com.weddly.gift.dto.GiftDtos.*;
import com.weddly.gift.entity.GiftEnums.*;
import com.weddly.gift.service.GiftService;
import com.weddly.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class GiftController {

    private final GiftService giftService;

    public GiftController(GiftService giftService) {
        this.giftService = giftService;
    }

    @GetMapping("/events/{eventId}/gifts")
    public ResponseEntity<ApiResponse<Page<GiftResponse>>> listGifts(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @RequestParam(required = false) GiftStatus status,
            @RequestParam(required = false) GiftCategory category,
            @RequestParam(required = false) GiftPriority priority,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                giftService.listGifts(user.userId(), eventId, status, category, priority, search, pageable)
        ));
    }

    @PostMapping("/events/{eventId}/gifts")
    public ResponseEntity<ApiResponse<GiftResponse>> addGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody CreateGiftRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Gift added to registry", giftService.addGift(user.userId(), eventId, request)));
    }

    @GetMapping("/gifts/{giftId}")
    public ResponseEntity<ApiResponse<GiftResponse>> getGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId
    ) {
        return ResponseEntity.ok(ApiResponse.ok(giftService.getGift(user.userId(), giftId)));
    }

    @PutMapping("/gifts/{giftId}")
    public ResponseEntity<ApiResponse<GiftResponse>> updateGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId,
            @Valid @RequestBody CreateGiftRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(giftService.updateGift(user.userId(), giftId, request)));
    }

    @PatchMapping("/gifts/{giftId}/status")
    public ResponseEntity<ApiResponse<GiftResponse>> updateStatus(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId,
            @Valid @RequestBody UpdateStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(giftService.updateStatus(user.userId(), giftId, request.status())));
    }

    @DeleteMapping("/gifts/{giftId}")
    public ResponseEntity<ApiResponse<Void>> deleteGift(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID giftId
    ) {
        giftService.deleteGift(user.userId(), giftId);
        return ResponseEntity.ok(ApiResponse.ok("Gift removed", null));
    }

    @PostMapping("/gifts/parse-url")
    public ResponseEntity<ApiResponse<ParsedProductResponse>> parseProductUrl(
            @Valid @RequestBody ParseUrlRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(giftService.parseProductUrl(request.url())));
    }
}
