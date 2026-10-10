package com.terranova.service;

import com.terranova.dto.request.AuthRequests.ChangePasswordRequest;
import com.terranova.dto.request.AuthRequests.LoginRequest;
import com.terranova.dto.request.AuthRequests.RegisterRequest;
import com.terranova.dto.response.AuthResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.ConflictException;
import com.terranova.exception.ForbiddenException;
import com.terranova.exception.UnauthorizedException;
import com.terranova.model.Role;
import com.terranova.model.User;
import com.terranova.repository.UserRepository;
import com.terranova.security.AuthUser;
import com.terranova.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final JwtService jwtService = new JwtService("test-secret-test-secret-test-secret-0123456789", 24);
    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(userRepository, encoder, jwtService, Clock.systemDefaultZone());
    }

    private User storedUser(String password, boolean active) {
        User u = new User();
        u.setId("u1");
        u.setName("Aryan");
        u.setEmail("user@terranova.com");
        u.setPasswordHash(encoder.encode(password));
        u.setRole(Role.USER);
        u.setActive(active);
        return u;
    }

    @Test
    void registerCreatesUserRoleWithHashedPasswordAndToken() {
        when(userRepository.existsByEmail("new@terranova.com")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId("generated-id");
            return u;
        });

        AuthResponse res = service.register(
                new RegisterRequest("New User", "  New@Terranova.com ", "secret1", "9876543210", "Tata Nexon EV"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("new@terranova.com");
        assertThat(saved.getRole()).isEqualTo(Role.USER);
        assertThat(saved.getPasswordHash()).isNotEqualTo("secret1");
        assertThat(encoder.matches("secret1", saved.getPasswordHash())).isTrue();

        assertThat(res.user().role()).isEqualTo(Role.USER);
        assertThat(res.user().email()).isEqualTo("new@terranova.com");
        Optional<AuthUser> principal = jwtService.parse(res.token());
        assertThat(principal).contains(new AuthUser("generated-id", "new@terranova.com", Role.USER));
    }

    @Test
    void registerDuplicateEmailIsConflict() {
        when(userRepository.existsByEmail("user@terranova.com")).thenReturn(true);
        assertThatThrownBy(() -> service.register(
                new RegisterRequest("X", "user@terranova.com", "secret1", "9876543210", null)))
                .isInstanceOf(ConflictException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void loginReturnsTokenForValidCredentials() {
        when(userRepository.findByEmail("user@terranova.com")).thenReturn(Optional.of(storedUser("user123", true)));
        AuthResponse res = service.login(new LoginRequest("USER@terranova.com", "user123"));
        assertThat(res.token()).isNotBlank();
        assertThat(res.user().id()).isEqualTo("u1");
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() {
        when(userRepository.findByEmail("user@terranova.com")).thenReturn(Optional.of(storedUser("user123", true)));
        assertThatThrownBy(() -> service.login(new LoginRequest("user@terranova.com", "nope")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void loginWithUnknownEmailIsUnauthorized() {
        when(userRepository.findByEmail("ghost@terranova.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login(new LoginRequest("ghost@terranova.com", "x")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void deactivatedUserGetsForbiddenOnLogin() {
        when(userRepository.findByEmail("user@terranova.com")).thenReturn(Optional.of(storedUser("user123", false)));
        assertThatThrownBy(() -> service.login(new LoginRequest("user@terranova.com", "user123")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void changePasswordRequiresCorrectCurrentPassword() {
        when(userRepository.findById("u1")).thenReturn(Optional.of(storedUser("user123", true)));
        assertThatThrownBy(() -> service.changePassword("u1", new ChangePasswordRequest("wrong", "newpass1")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void changePasswordStoresNewHash() {
        User u = storedUser("user123", true);
        when(userRepository.findById("u1")).thenReturn(Optional.of(u));
        service.changePassword("u1", new ChangePasswordRequest("user123", "newpass1"));
        assertThat(encoder.matches("newpass1", u.getPasswordHash())).isTrue();
        verify(userRepository).save(u);
    }
}
