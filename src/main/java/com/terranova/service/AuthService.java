package com.terranova.service;

import com.terranova.dto.request.AuthRequests.ChangePasswordRequest;
import com.terranova.dto.request.AuthRequests.LoginRequest;
import com.terranova.dto.request.AuthRequests.RegisterRequest;
import com.terranova.dto.request.AuthRequests.UpdateProfileRequest;
import com.terranova.dto.response.AuthResponse;
import com.terranova.dto.response.UserResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.ConflictException;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.NotFoundException;
import com.terranova.exception.UnauthorizedException;
import com.terranova.model.Role;
import com.terranova.model.User;
import com.terranova.repository.UserRepository;
import com.terranova.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;

/** Registration, login and self-service profile management. */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
    }

    public AuthResponse register(RegisterRequest req) {
        String email = normalizeEmail(req.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Email already registered");
        }
        User user = new User();
        user.setName(req.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setPhone(req.phone().trim());
        user.setVehicleType(blankToNull(req.vehicleType()));
        user.setRole(Role.USER);
        user.setActive(true);
        user.setCreatedAt(LocalDateTime.now(clock));
        User saved = userRepository.save(user);
        return new AuthResponse(jwtService.generateToken(saved), UserResponse.from(saved));
    }

    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByEmail(normalizeEmail(req.email()))
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));
        if (!user.isActive()) {
            throw new ForbiddenException("Account is deactivated. Please contact support.");
        }
        return new AuthResponse(jwtService.generateToken(user), UserResponse.from(user));
    }

    public UserResponse me(String userId) {
        return UserResponse.from(getUser(userId));
    }

    public UserResponse updateMe(String userId, UpdateProfileRequest req) {
        User user = getUser(userId);
        if (req.name() != null && !req.name().isBlank()) {
            user.setName(req.name().trim());
        }
        if (req.phone() != null && !req.phone().isBlank()) {
            user.setPhone(req.phone().trim());
        }
        if (req.vehicleType() != null) {
            user.setVehicleType(blankToNull(req.vehicleType()));
        }
        return UserResponse.from(userRepository.save(user));
    }

    public void changePassword(String userId, ChangePasswordRequest req) {
        User user = getUser(userId);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
    }

    private User getUser(String userId) {
        return userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
