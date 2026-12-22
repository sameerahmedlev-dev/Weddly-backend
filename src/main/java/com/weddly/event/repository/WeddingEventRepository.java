package com.weddly.event.repository;

import com.weddly.event.entity.WeddingEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WeddingEventRepository extends JpaRepository<WeddingEventEntity, UUID> {
    Optional<WeddingEventEntity> findByIdAndDeletedAtIsNull(UUID id);
    Optional<WeddingEventEntity> findByInviteCodeIgnoreCaseAndDeletedAtIsNull(String inviteCode);
    Optional<WeddingEventEntity> findByPublicInviteTokenHashAndDeletedAtIsNull(String publicInviteTokenHash);

    @Query("""
        SELECT e FROM WeddingEventEntity e
        WHERE e.deletedAt IS NULL AND (
            e.ownerUserId = :userId OR EXISTS (
                SELECT 1 FROM EventMemberEntity m
                WHERE m.eventId = e.id AND m.userId = :userId AND m.revokedAt IS NULL
                  AND m.approvalStatus = 'APPROVED'
            )
        )
        ORDER BY e.eventDate ASC
    """)
    List<WeddingEventEntity> findAccessibleByUser(UUID userId);
}
