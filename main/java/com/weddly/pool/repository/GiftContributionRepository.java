package com.weddly.pool.repository;

import com.weddly.pool.entity.GiftContributionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GiftContributionRepository extends JpaRepository<GiftContributionEntity, UUID> {
    Optional<GiftContributionEntity> findByIdempotencyKey(String idempotencyKey);
    List<GiftContributionEntity> findByPoolIdOrderByCreatedAtDesc(UUID poolId);
    List<GiftContributionEntity> findByContributorUserIdOrderByCreatedAtDesc(UUID contributorUserId);
}
