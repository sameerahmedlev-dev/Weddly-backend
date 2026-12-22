package com.weddly.auth.repository;

import com.weddly.auth.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByEmailIgnoreCaseAndDeletedAtIsNull(String email);
    Optional<UserEntity> findByPhoneAndDeletedAtIsNull(String phone);
    boolean existsByEmailIgnoreCaseAndDeletedAtIsNull(String email);
}
