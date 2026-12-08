package com.insureflow.policy.dto;

import com.insureflow.common.security.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "Username or email is required")
            String usernameOrEmail,
            @NotBlank(message = "Password is required")
            String password
    ) {
    }

    public record RegisterRequest(
            @NotBlank(message = "Username is required")
            @Size(min = 3, max = 64, message = "Username must be between 3 and 64 characters")
            String username,
            @NotBlank(message = "Email is required")
            @Email(message = "Valid email is required")
            String email,
            @NotBlank(message = "Full name is required")
            @Size(min = 2, max = 120, message = "Full name must be between 2 and 120 characters")
            String fullName,
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
            String password
    ) {
    }

    public record UserSummary(
            Long id,
            String username,
            String email,
            String fullName,
            Role role
    ) {
    }

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresInMs,
            UserSummary user
    ) {
    }
}
