package com.terranova.dto.response;

public record AuthResponse(String token, UserResponse user) {
}
