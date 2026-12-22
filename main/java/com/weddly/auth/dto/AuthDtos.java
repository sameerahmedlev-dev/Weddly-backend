package com.weddly.auth.dto;

import com.weddly.auth.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Email @Size(max = 180) String email,
            @NotBlank @Size(min = 6, max = 100) String password,
            @Size(max = 30) String phone,
            Role role
    ) {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record VerifyEmailRequest(@NotBlank String token) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 6, max = 100) String newPassword
    ) {}

    public record UpdateProfileRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Size(max = 30) String phone,
            @Size(max = 100) String city,
            @Size(max = 1000) String bio,
            Boolean pushNotificationsEnabled,
            Boolean emailUpdatesEnabled
    ) {}

    public record UserProfileResponse(
            UUID id,
            String fullName,
            String email,
            String phone,
            String city,
            String bio,
            String avatarUrl,
            boolean emailVerified,
            boolean pushNotificationsEnabled,
            boolean emailUpdatesEnabled,
            Set<Role> roles
    ) {}

    public record AuthResponse(
            String accessToken,
            String refreshToken,
            UserProfileResponse user
    ) {}
}
