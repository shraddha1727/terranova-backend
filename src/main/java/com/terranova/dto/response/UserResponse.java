package com.terranova.dto.response;

import com.terranova.model.Role;
import com.terranova.model.User;

import java.time.LocalDateTime;

/** Public view of a user - never exposes the password hash. */
public record UserResponse(
        String id,
        String name,
        String email,
        String phone,
        String vehicleType,
        Role role,
        boolean active,
        LocalDateTime createdAt) {

    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getPhone(), u.getVehicleType(),
                u.getRole(), u.isActive(), u.getCreatedAt());
    }
}
