package com.terranova.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request bodies for the /api/auth endpoints. */
public final class AuthRequests {

    private AuthRequests() {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 100) String password,
            @NotBlank @Pattern(regexp = "^[+]?[0-9 -]{7,15}$", message = "must be a valid phone number") String phone,
            @Size(max = 80) String vehicleType) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password) {
    }

    public record UpdateProfileRequest(
            @Size(min = 1, max = 80) String name,
            @Pattern(regexp = "^[+]?[0-9 -]{7,15}$", message = "must be a valid phone number") String phone,
            @Size(max = 80) String vehicleType) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 6, max = 100) String newPassword) {
    }
}
