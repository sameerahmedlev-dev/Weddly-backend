package com.weddly.gift.repository;

import com.weddly.gift.entity.GiftEntity;
import com.weddly.gift.entity.GiftEnums.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GiftRepository extends JpaRepository<GiftEntity, UUID> {

    Optional<GiftEntity> findByIdAndDeletedAtIsNull(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM GiftEntity g WHERE g.id = :id AND g.deletedAt IS NULL")
    Optional<GiftEntity> findByIdForUpdate(UUID id);

    List<GiftEntity> findByEventIdAndDeletedAtIsNull(UUID eventId);

    @Query("""
        SELECT g FROM GiftEntity g
        WHERE g.eventId = :eventId AND g.deletedAt IS NULL
          AND (:status IS NULL OR g.status = :status)
          AND (:category IS NULL OR g.category = :category)
          AND (:priority IS NULL OR g.priority = :priority)
          AND (:search IS NULL OR LOWER(g.title) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(COALESCE(g.storeName, '')) LIKE LOWER(CONCAT('%', :search, '%')))
    """)
    Page<GiftEntity> searchGifts(
            UUID eventId,
            GiftStatus status,
            GiftCategory category,
            GiftPriority priority,
            String search,
            Pageable pageable
    );
}
