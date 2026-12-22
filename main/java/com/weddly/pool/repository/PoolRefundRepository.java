package com.weddly.pool.repository;

import com.weddly.pool.entity.PoolRefundEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PoolRefundRepository extends JpaRepository<PoolRefundEntity, UUID> {
    Optional<PoolRefundEntity> findByContributionId(UUID contributionId);
    Optional<PoolRefundEntity> findByIdempotencyKey(String idempotencyKey);
    List<PoolRefundEntity> findByPoolIdOrderByCreatedAtDesc(UUID poolId);
    List<PoolRefundEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
