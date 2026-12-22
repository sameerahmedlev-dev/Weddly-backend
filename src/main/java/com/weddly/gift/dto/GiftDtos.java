package com.weddly.gift.dto;

import com.weddly.gift.entity.GiftEnums.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class GiftDtos {
    private GiftDtos() {}

    public record CreateGiftRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 3000) String description,
            @NotNull @DecimalMin("1.00") BigDecimal price,
            @NotNull GiftCategory category,
            GiftPriority priority,
            @Min(1) @Max(50) Integer quantityNeeded,
            @Size(max = 120) String storeName,
            @Size(max = 1000) String productUrl,
            List<String> imageUrls,
            boolean urlImported,
            @Size(max = 1000) String notes
    ) {}

    public record UpdateStatusRequest(@NotNull GiftStatus status) {}

    public record ParseUrlRequest(@NotBlank @Size(max = 1000) String url) {}

    public record ParsedProductResponse(
            String title,
            String description,
            BigDecimal price,
            String storeName,
            GiftCategory category,
            String imageUrl,
            String productUrl
    ) {}

    public record GiftResponse(
            UUID id,
            UUID eventId,
            String title,
            String description,
            BigDecimal price,
            GiftCategory category,
            GiftPriority priority,
            GiftStatus status,
            GiftingMethod giftingMethod,
            String storeName,
            String productUrl,
            List<String> imageUrls,
            int quantityNeeded,
            boolean urlImported,
            String notes,
            Instant createdAt
    ) {}
}
