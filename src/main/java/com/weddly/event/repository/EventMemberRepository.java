package com.weddly.event.repository;

import com.weddly.event.entity.EventMemberEntity;
import com.weddly.event.entity.EventMemberEntity.ApprovalStatus;
import com.weddly.event.entity.EventMemberEntity.RsvpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventMemberRepository extends JpaRepository<EventMemberEntity, UUID> {
    List<EventMemberEntity> findByEventIdAndRevokedAtIsNullOrderByCreatedAtDesc(UUID eventId);
    Optional<EventMemberEntity> findByEventIdAndUserIdAndRevokedAtIsNull(UUID eventId, UUID userId);
    Optional<EventMemberEntity> findByEventIdAndGuestEmailIgnoreCase(UUID eventId, String email);
    Optional<EventMemberEntity> findByEventIdAndGuestPhoneAndRevokedAtIsNull(UUID eventId, String guestPhone);
    Optional<EventMemberEntity> findByIdAndEventId(UUID id, UUID eventId);

    @Query("""
        SELECT m FROM EventMemberEntity m
        WHERE m.eventId = :eventId AND m.revokedAt IS NULL
          AND (:approvalStatus IS NULL OR m.approvalStatus = :approvalStatus)
          AND (:rsvpStatus IS NULL OR m.rsvpStatus = :rsvpStatus)
          AND (:search IS NULL OR LOWER(m.guestName) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(COALESCE(m.guestPhone, '')) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(COALESCE(m.guestEmail, '')) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY m.registeredAt DESC
    """)
    Page<EventMemberEntity> searchGuests(
            UUID eventId,
            ApprovalStatus approvalStatus,
            RsvpStatus rsvpStatus,
            String search,
            Pageable pageable
    );
}
