package Tomato_live.auth;

import Tomato_live.auth.dto.LoginRequest;
import Tomato_live.email.EmailVerificationService;
import Tomato_live.notification.NotificationService;
import Tomato_live.security.JwtService;
import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceLoginAliasTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final JwtService jwt = mock(JwtService.class);

    private final AuthService service = new AuthService(
            users,
            encoder,
            jwt,
            mock(NotificationService.class),
            mock(EmailVerificationService.class)
    );

    private User account(String email, Role role, boolean enabled) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setName("Test Account");
        user.setEmail(email);
        user.setRole(role);
        user.setPassword("test-hash");
        user.setEnabled(enabled);

        when(users.findByEmail(email)).thenReturn(Optional.of(user));
        when(encoder.matches("test-password", "test-hash")).thenReturn(true);
        when(jwt.generateToken(user)).thenReturn("test-token");

        return user;
    }

    @Test
    void restaurantAliasWorks() {
        User user = account(
                "demo-restaurant-pizza-planet@tomato.invalid",
                Role.RESTAURANT, true
        );

        assertNotNull(service.login(new LoginRequest(
                "restaurant@tomato.invalid", "test-password"
        )));

        verify(jwt).generateToken(user);
    }

    @Test
    void riderAliasWorks() {
        User user = account(
                "demo-rider-001@tomato.invalid",
                Role.RIDER, true
        );

        assertNotNull(service.login(new LoginRequest(
                "rider@tomato.invalid", "test-password"
        )));

        verify(jwt).generateToken(user);
    }

    @Test
    void originalLoginStillWorks() {
        String email = "demo-rider-001@tomato.invalid";

        account(email, Role.RIDER, true);

        assertNotNull(service.login(new LoginRequest(
                email, "test-password"
        )));
    }

    @Test
    void incorrectPasswordIsRejected() {
        account("demo-rider-001@tomato.invalid", Role.RIDER, true);

        var error = assertThrows(ResponseStatusException.class,
                () -> service.login(new LoginRequest(
                        "rider@tomato.invalid", "incorrect-password"
                )));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verifyNoInteractions(jwt);
    }

    @Test
    void disabledAccountIsRejected() {
        account("demo-rider-001@tomato.invalid", Role.RIDER, false);

        var error = assertThrows(ResponseStatusException.class,
                () -> service.login(new LoginRequest(
                        "rider@tomato.invalid", "test-password"
                )));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(jwt);
    }

    @Test
    void wrongRoleIsRejected() {
        account("demo-rider-001@tomato.invalid", Role.ADMIN, true);

        var error = assertThrows(ResponseStatusException.class,
                () -> service.login(new LoginRequest(
                        "rider@tomato.invalid", "test-password"
                )));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verifyNoInteractions(jwt);
    }
}
