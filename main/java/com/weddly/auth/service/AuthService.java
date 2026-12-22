package com.weddly.auth.service;

import com.weddly.audit.AuditService;
import com.weddly.auth.dto.AuthDtos.*;
import com.weddly.auth.entity.*;
import com.weddly.auth.repository.*;
import com.weddly.common.ApiException;
import com.weddly.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            VerificationTokenRepository verificationTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.verificationTokenRepository = verificationTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCaseAndDeletedAtIsNull(email)) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists.");
        }

        Role assignedRole = (request.role() == Role.COUPLE || request.role() == Role.ORGANIZER)
                ? request.role()
                : Role.GUEST;

        UserEntity user = new UserEntity();
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone() != null ? request.phone().trim() : null);
        user.setRoles(Set.of(assignedRole));
        user = userRepository.save(user);

        createVerificationToken(user, VerificationTokenEntity.TokenType.EMAIL_VERIFICATION, 24);
        auditService.record(user.getId(), null, "USER_REGISTERED", "USER", user.getId(), assignedRole.name());

        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        UserEntity user = userRepository.findByEmailIgnoreCaseAndDeletedAtIsNull(request.email().trim())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password."));

        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password.");
        }

        auditService.record(user.getId(), null, "USER_LOGIN", "USER", user.getId(), null);
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse refresh(RefreshRequest request) {
        String hash = jwtService.sha256(request.refreshToken());
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> ApiException.unauthorized("Invalid refresh token."));

        if (!existing.isActive()) {
            throw ApiException.unauthorized("Refresh token has expired or been revoked.");
        }

        String nextRaw = jwtService.generateOpaqueToken();
        String nextHash = jwtService.sha256(nextRaw);

        existing.setRevokedAt(Instant.now());
        existing.setReplacedByTokenHash(nextHash);
        refreshTokenRepository.save(existing);

        RefreshTokenEntity next = new RefreshTokenEntity();
        next.setUser(existing.getUser());
        next.setTokenHash(nextHash);
        next.setExpiresAt(Instant.now().plusMillis(jwtService.getRefreshExpirationMs()));
        refreshTokenRepository.save(next);

        UserEntity user = existing.getUser();
        String access = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRoles());
        return new AuthResponse(access, nextRaw, toProfile(user));
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;
        String hash = jwtService.sha256(refreshToken);
        refreshTokenRepository.findByTokenHash(hash).ifPresent(rt -> {
            rt.setRevokedAt(Instant.now());
            refreshTokenRepository.save(rt);
        });
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        String hash = jwtService.sha256(rawToken);
        VerificationTokenEntity token = verificationTokenRepository
                .findByTokenHashAndTokenType(hash, VerificationTokenEntity.TokenType.EMAIL_VERIFICATION)
                .orElseThrow(() -> ApiException.badRequest("INVALID_TOKEN", "Invalid verification token."));

        if (!token.isValid()) {
            throw ApiException.badRequest("TOKEN_EXPIRED", "Verification token has expired or was already used.");
        }

        token.setUsedAt(Instant.now());
        verificationTokenRepository.save(token);

        UserEntity user = token.getUser();
        user.setEmailVerified(true);
        userRepository.save(user);
        auditService.record(user.getId(), null, "EMAIL_VERIFIED", "USER", user.getId(), null);
    }

    @Transactional
    public String requestPasswordReset(String email) {
        return userRepository.findByEmailIgnoreCaseAndDeletedAtIsNull(email.trim())
                .map(user -> createVerificationToken(user, VerificationTokenEntity.TokenType.PASSWORD_RESET, 2))
                .orElse("");
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String hash = jwtService.sha256(request.token());
        VerificationTokenEntity token = verificationTokenRepository
                .findByTokenHashAndTokenType(hash, VerificationTokenEntity.TokenType.PASSWORD_RESET)
                .orElseThrow(() -> ApiException.badRequest("INVALID_TOKEN", "Invalid password reset token."));

        if (!token.isValid()) {
            throw ApiException.badRequest("TOKEN_EXPIRED", "Password reset token has expired or was already used.");
        }

        token.setUsedAt(Instant.now());
        verificationTokenRepository.save(token);

        UserEntity user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        auditService.record(user.getId(), null, "PASSWORD_RESET", "USER", user.getId(), null);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));
        return toProfile(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found."));
        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone() != null ? request.phone().trim() : null);
        user.setCity(request.city() != null ? request.city().trim() : null);
        user.setBio(request.bio() != null ? request.bio().trim() : null);
        if (request.pushNotificationsEnabled() != null) {
            user.setPushNotificationsEnabled(request.pushNotificationsEnabled());
        }
        if (request.emailUpdatesEnabled() != null) {
            user.setEmailUpdatesEnabled(request.emailUpdatesEnabled());
        }
        return toProfile(userRepository.save(user));
    }

    private AuthResponse issueTokens(UserEntity user) {
        String access = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRoles());
        String rawRefresh = jwtService.generateOpaqueToken();
        RefreshTokenEntity rt = new RefreshTokenEntity();
        rt.setUser(user);
        rt.setTokenHash(jwtService.sha256(rawRefresh));
        rt.setExpiresAt(Instant.now().plusMillis(jwtService.getRefreshExpirationMs()));
        refreshTokenRepository.save(rt);
        return new AuthResponse(access, rawRefresh, toProfile(user));
    }

    private String createVerificationToken(UserEntity user, VerificationTokenEntity.TokenType type, int hours) {
        String raw = jwtService.generateOpaqueToken();
        VerificationTokenEntity entity = new VerificationTokenEntity();
        entity.setUser(user);
        entity.setTokenHash(jwtService.sha256(raw));
        entity.setTokenType(type);
        entity.setExpiresAt(Instant.now().plus(hours, ChronoUnit.HOURS));
        verificationTokenRepository.save(entity);
        return raw;
    }

    public static UserProfileResponse toProfile(UserEntity user) {
        return new UserProfileResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getCity(),
                user.getBio(),
                user.getAvatarUrl(),
                user.isEmailVerified(),
                user.isPushNotificationsEnabled(),
                user.isEmailUpdatesEnabled(),
                user.getRoles()
        );
    }
}
