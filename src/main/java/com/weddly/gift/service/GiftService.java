package com.weddly.gift.service;

import com.weddly.audit.AuditService;
import com.weddly.common.ApiException;
import com.weddly.event.entity.WeddingEventEntity;
import com.weddly.event.service.EventService;
import com.weddly.gift.dto.GiftDtos.*;
import com.weddly.gift.entity.GiftEntity;
import com.weddly.gift.entity.GiftEnums.*;
import com.weddly.gift.repository.GiftRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class GiftService {

    private final GiftRepository giftRepository;
    private final EventService eventService;
    private final AuditService auditService;

    public GiftService(
            GiftRepository giftRepository,
            EventService eventService,
            AuditService auditService
    ) {
        this.giftRepository = giftRepository;
        this.eventService = eventService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public Page<GiftResponse> listGifts(
            UUID userId,
            UUID eventId,
            GiftStatus status,
            GiftCategory category,
            GiftPriority priority,
            String search,
            Pageable pageable
    ) {
        eventService.requireMemberAccess(eventId, userId);
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        return giftRepository.searchGifts(eventId, status, category, priority, cleanSearch, pageable)
                .map(GiftService::toResponse);
    }

    @Transactional(readOnly = true)
    public GiftResponse getGift(UUID userId, UUID giftId) {
        GiftEntity gift = giftRepository.findByIdAndDeletedAtIsNull(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        eventService.requireMemberAccess(gift.getEventId(), userId);
        return toResponse(gift);
    }

    @Transactional
    public GiftResponse addGift(UUID userId, UUID eventId, CreateGiftRequest req) {
        WeddingEventEntity event = eventService.requireAdminAccess(eventId, userId);
        if (!event.isRegistryEnabled()) {
            throw ApiException.badRequest("REGISTRY_DISABLED", "The gift registry is currently disabled for this event.");
        }

        GiftEntity gift = new GiftEntity();
        gift.setEventId(eventId);
        gift.setCreatedByUserId(userId);
        gift.setTitle(req.title().trim());
        gift.setDescription(req.description());
        gift.setPrice(req.price());
        gift.setCategory(req.category());
        gift.setPriority(req.priority() != null ? req.priority() : GiftPriority.PREFERRED);
        gift.setQuantityNeeded(req.quantityNeeded() != null ? req.quantityNeeded() : 1);
        gift.setStoreName(req.storeName());
        gift.setProductUrl(sanitizeExternalUrl(req.productUrl()));
        gift.setImageUrls(req.imageUrls() != null ? req.imageUrls() : List.of());
        gift.setUrlImported(req.urlImported());
        gift.setNotes(req.notes());
        gift = giftRepository.save(gift);

        auditService.record(userId, eventId, "GIFT_ADDED", "GIFT", gift.getId(), gift.getTitle());
        return toResponse(gift);
    }

    @Transactional
    public GiftResponse updateGift(UUID userId, UUID giftId, CreateGiftRequest req) {
        GiftEntity gift = giftRepository.findByIdForUpdate(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        eventService.requireAdminAccess(gift.getEventId(), userId);

        gift.setTitle(req.title().trim());
        gift.setDescription(req.description());
        gift.setPrice(req.price());
        gift.setCategory(req.category());
        if (req.priority() != null) gift.setPriority(req.priority());
        if (req.quantityNeeded() != null) gift.setQuantityNeeded(req.quantityNeeded());
        gift.setStoreName(req.storeName());
        gift.setProductUrl(sanitizeExternalUrl(req.productUrl()));
        if (req.imageUrls() != null) gift.setImageUrls(req.imageUrls());
        gift.setNotes(req.notes());

        return toResponse(giftRepository.save(gift));
    }

    @Transactional
    public GiftResponse updateStatus(UUID userId, UUID giftId, GiftStatus targetStatus) {
        GiftEntity gift = giftRepository.findByIdForUpdate(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        eventService.requireAdminAccess(gift.getEventId(), userId);

        if (gift.getStatus() == GiftStatus.PURCHASED && targetStatus != GiftStatus.PURCHASED) {
            throw ApiException.conflict("INVALID_TRANSITION", "Purchased gifts cannot be reopened.");
        }
        gift.setStatus(targetStatus);
        if (targetStatus == GiftStatus.AVAILABLE) {
            gift.setGiftingMethod(GiftingMethod.NONE);
        }
        return toResponse(giftRepository.save(gift));
    }

    @Transactional
    public void deleteGift(UUID userId, UUID giftId) {
        GiftEntity gift = giftRepository.findByIdForUpdate(giftId)
                .orElseThrow(() -> ApiException.notFound("Gift not found."));
        eventService.requireAdminAccess(gift.getEventId(), userId);

        if (gift.getStatus() == GiftStatus.RESERVED || gift.getStatus() == GiftStatus.POOL_OPEN
                || gift.getStatus() == GiftStatus.FULLY_FUNDED) {
            throw ApiException.conflict(
                    "GIFT_IN_USE",
                    "Cannot delete a gift with an active reservation or group pool. Cancel or mark unavailable instead."
            );
        }
        gift.setDeletedAt(Instant.now());
        giftRepository.save(gift);
    }

    /**
     * Validates external product URLs against SSRF (blocks localhost/private IPs)
     * and extracts metadata safely with graceful fallback.
     */
    public ParsedProductResponse parseProductUrl(String rawUrl) {
        String safeUrl = sanitizeExternalUrl(rawUrl);
        if (safeUrl == null) {
            throw ApiException.badRequest("INVALID_URL", "Please provide a valid public http(s) product URL.");
        }
        URI uri = URI.create(safeUrl);
        String host = uri.getHost() != null ? uri.getHost().replaceFirst("^www\\.", "") : "Partner Store";
        String path = uri.getPath() != null ? uri.getPath() : "";
        String slug = path.isBlank() ? "Curated Wedding Gift"
                : path.substring(path.lastIndexOf('/') + 1).replace('-', ' ').replace('_', ' ').trim();

        return new ParsedProductResponse(
                slug.isBlank() ? "Imported Registry Item" : toTitleCase(slug),
                "Imported from " + host + ". Review and edit details before publishing.",
                new BigDecimal("14990.00"),
                host,
                GiftCategory.HOME_DECOR,
                "",
                safeUrl
        );
    }

    private static String sanitizeExternalUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return null;
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw ApiException.badRequest("INVALID_URL", "URL must start with http:// or https://");
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw ApiException.badRequest("INVALID_URL", "URL host is missing.");
            }
            InetAddress addr = InetAddress.getByName(host);
            if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isSiteLocalAddress()) {
                throw ApiException.badRequest("UNSAFE_URL", "Private or local network URLs are not permitted.");
            }
            return uri.toString();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.badRequest("INVALID_URL", "Invalid product URL.");
        }
    }

    private static String toTitleCase(String input) {
        String[] parts = input.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.isEmpty() ? "Imported Registry Item" : sb.toString();
    }

    public static GiftResponse toResponse(GiftEntity g) {
        return new GiftResponse(
                g.getId(), g.getEventId(), g.getTitle(), g.getDescription(), g.getPrice(),
                g.getCategory(), g.getPriority(), g.getStatus(), g.getGiftingMethod(),
                g.getStoreName(), g.getProductUrl(), g.getImageUrls(), g.getQuantityNeeded(),
                g.isUrlImported(), g.getNotes(), g.getCreatedAt()
        );
    }
}
