package com.weddly.gift.entity;

import com.weddly.gift.entity.GiftEnums.*;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "gifts")
public class GiftEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "created_by_user_id", nullable = false)
    private UUID createdByUserId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private GiftCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private GiftPriority priority = GiftPriority.PREFERRED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private GiftStatus status = GiftStatus.AVAILABLE;

    @Enumerated(EnumType.STRING)
    @Column(name = "gifting_method", nullable = false, length = 32)
    private GiftingMethod giftingMethod = GiftingMethod.NONE;

    @Column(name = "store_name", length = 120)
    private String storeName;

    @Column(name = "product_url", columnDefinition = "TEXT")
    private String productUrl;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "image_urls", nullable = false)
    private List<String> imageUrls = new ArrayList<>();

    @Column(name = "quantity_needed", nullable = false)
    private int quantityNeeded = 1;

    @Column(name = "is_url_imported", nullable = false)
    private boolean urlImported = false;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID eventId) { this.eventId = eventId; }
    public UUID getCreatedByUserId() { return createdByUserId; }
    public void setCreatedByUserId(UUID createdByUserId) { this.createdByUserId = createdByUserId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public GiftCategory getCategory() { return category; }
    public void setCategory(GiftCategory category) { this.category = category; }
    public GiftPriority getPriority() { return priority; }
    public void setPriority(GiftPriority priority) { this.priority = priority; }
    public GiftStatus getStatus() { return status; }
    public void setStatus(GiftStatus status) { this.status = status; }
    public GiftingMethod getGiftingMethod() { return giftingMethod; }
    public void setGiftingMethod(GiftingMethod giftingMethod) { this.giftingMethod = giftingMethod; }
    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public String getProductUrl() { return productUrl; }
    public void setProductUrl(String productUrl) { this.productUrl = productUrl; }
    public List<String> getImageUrls() { return imageUrls; }
    public void setImageUrls(List<String> imageUrls) { this.imageUrls = imageUrls != null ? imageUrls : new ArrayList<>(); }
    public int getQuantityNeeded() { return quantityNeeded; }
    public void setQuantityNeeded(int quantityNeeded) { this.quantityNeeded = quantityNeeded; }
    public boolean isUrlImported() { return urlImported; }
    public void setUrlImported(boolean urlImported) { this.urlImported = urlImported; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
