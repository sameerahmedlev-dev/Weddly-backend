package com.weddly.auth.repository;

import com.weddly.auth.entity.VerificationTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface VerificationTokenRepository extends JpaRepository<VerificationTokenEntity, UUID> {
    Optional<VerificationTokenEntity> findByTokenHashAndTokenType(
            String tokenHash,
            VerificationTokenEntity.TokenType tokenType
    );
}
