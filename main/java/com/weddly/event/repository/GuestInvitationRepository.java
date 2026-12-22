package com.weddly.event.repository;

import com.weddly.event.entity.GuestInvitationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GuestInvitationRepository extends JpaRepository<GuestInvitationEntity, UUID> {
    Optional<GuestInvitationEntity> findByTokenHash(String tokenHash);
    List<GuestInvitationEntity> findByEventIdOrderByCreatedAtDesc(UUID eventId);
}
