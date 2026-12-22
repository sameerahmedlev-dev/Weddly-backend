package com.weddly.notification.repository;

import com.weddly.notification.entity.NotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<NotificationEntity, UUID> {
    List<NotificationEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<NotificationEntity> findByDedupKey(String dedupKey);
    Optional<NotificationEntity> findByIdAndUserId(UUID id, UUID userId);
}
