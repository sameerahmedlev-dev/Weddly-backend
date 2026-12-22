package com.weddly.pool.repository;

import com.weddly.pool.entity.GiftPoolEntity;
import com.weddly.pool.entity.GiftPoolEntity.PoolStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GiftPoolRepository extends JpaRepository<GiftPoolEntity, UUID> {
    Optional<GiftPoolEntity> findByIdempotencyKey(String idempotencyKey);
    List<GiftPoolEntity> findByEventIdAndStatusNotOrderByCreatedAtDesc(UUID eventId, PoolStatus excluded);
    Optional<GiftPoolEntity> findByGiftIdAndStatusIn(UUID giftId, List<PoolStatus> statuses);
    List<GiftPoolEntity> findByStatusInAndDeadlineBefore(List<PoolStatus> statuses, java.time.Instant cutoff);
    List<GiftPoolEntity> findByStatusInAndDeadlineBetween(
            List<PoolStatus> statuses,
            java.time.Instant start,
            java.time.Instant end
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM GiftPoolEntity p WHERE p.id = :id")
    Optional<GiftPoolEntity> findByIdForUpdate(UUID id);
}
