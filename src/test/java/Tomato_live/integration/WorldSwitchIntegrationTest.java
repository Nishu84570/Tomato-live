package Tomato_live.integration;

import Tomato_live.auth.RefreshSessionService;
import Tomato_live.email.EmailVerificationService;
import Tomato_live.security.JwtService;
import Tomato_live.user.AccountWorld;
import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.spec.SecretKeySpec;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorldSwitchIntegrationTest
        extends IntegrationTestConfiguration {

    private record Fixture(
            User user,
            RefreshSessionService service,
            JwtDecoder decoder,
            String refreshToken,
            EmailVerificationService verification
    ) {}

    private Fixture createFixture(
            AccountWorld homeWorld,
            Role role,
            boolean enrollmentEnabled
    ) {

        UUID userId = UUID.randomUUID();

        String email =
                "world-switch-" + userId + "@tomato.example";

        jdbc.update("""
                INSERT INTO users (
                    id, name, email, password,
                    role, enabled, account_world
                )
                VALUES (?, ?, ?, ?, ?, TRUE, ?)
                """,
                userId,
                "World Switch Test",
                email,
                "test-password",
                role.name(),
                homeWorld.name()
        );

        User user = new User();

        user.setId(userId);
        user.setName("World Switch Test");
        user.setEmail(email);
        user.setRole(role);
        user.setEnabled(true);
        user.setAccountWorld(homeWorld);

        Long version = jdbc.queryForObject(
                "SELECT auth_version FROM users WHERE id = ?",
                Long.class,
                userId
        );

        ReflectionTestUtils.setField(
                user,
                "authVersion",
                version
        );

        UserRepository repository =
                mock(UserRepository.class);

        when(repository.findById(userId))
                .thenReturn(Optional.of(user));

        var key = new SecretKeySpec(
                new byte[32],
                "HmacSHA256"
        );

        var encoder = NimbusJwtEncoder
                .withSecretKey(key)
                .algorithm(MacAlgorithm.HS256)
                .build();

        JwtDecoder decoder = NimbusJwtDecoder
                .withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        JwtService jwtService = new JwtService(encoder);

        RefreshSessionService service =
                new RefreshSessionService(
                        jdbc,
                        repository,
                        jwtService,
                        decoder
                );

        EmailVerificationService verification =
                mock(EmailVerificationService.class);

        when(verification.isEnabled()).thenReturn(true);

        when(verification.requestCode(userId))
                .thenReturn(
                        EmailVerificationService.Result.QUEUED
                );

        ReflectionTestUtils.setField(
                service,
                "worldEmailVerification",
                verification
        );

        ReflectionTestUtils.setField(
                service,
                "worldExternalEmailEnabled",
                enrollmentEnabled
        );

        ReflectionTestUtils.setField(
                service,
                "worldEnrollmentEnabled",
                enrollmentEnabled
        );

        var credential = service.create(
                userId,
                jwtService.generateToken(user)
        );

        return new Fixture(
                user,
                service,
                decoder,
                credential.token(),
                verification
        );
    }

    @Test
    void legacyRealAccountCanOnlyUseVirtualSession() {

        transaction.executeWithoutResult(status -> {

            Fixture f = createFixture(
                    AccountWorld.REAL,
                    Role.CUSTOMER,
                    false
            );

            var virtualSession = f.service().refresh(
                    f.refreshToken(),
                    AccountWorld.VIRTUAL,
                    f.user().getId()
            );

            assertEquals(
                    AccountWorld.VIRTUAL,
                    virtualSession.response().world()
            );

            assertEquals(
                    "VIRTUAL",
                    f.decoder()
                            .decode(virtualSession.response().token())
                            .getClaimAsString("world")
            );

            var normalRefresh =
                    f.service().refresh(f.refreshToken());

            assertEquals(
                    AccountWorld.VIRTUAL,
                    normalRefresh.response().world()
            );

            var exception = assertThrows(
                    ResponseStatusException.class,
                    () -> f.service().refresh(
                            f.refreshToken(),
                            AccountWorld.REAL,
                            f.user().getId()
                    )
            );

            assertEquals(
                    HttpStatus.UNAUTHORIZED,
                    exception.getStatusCode()
            );

            // Historical account data remains untouched.
            assertEquals(
                    "REAL",
                    jdbc.queryForObject(
                            "SELECT account_world FROM users WHERE id = ?",
                            String.class,
                            f.user().getId()
                    )
            );

            verifyNoInteractions(f.verification());

            status.setRollbackOnly();
        });
    }

    @Test
    void anotherAccountCannotSwitchSession() {

        transaction.executeWithoutResult(status -> {

            Fixture f = createFixture(
                    AccountWorld.REAL,
                    Role.CUSTOMER,
                    true
            );

            var exception = assertThrows(
                    ResponseStatusException.class,
                    () -> f.service().refresh(
                            f.refreshToken(),
                            AccountWorld.VIRTUAL,
                            UUID.randomUUID()
                    )
            );

            assertEquals(
                    HttpStatus.UNAUTHORIZED,
                    exception.getStatusCode()
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void realEnrollmentDeniedWhenEmailDisabled() {

        transaction.executeWithoutResult(status -> {

            Fixture f = createFixture(
                    AccountWorld.VIRTUAL,
                    Role.CUSTOMER,
                    false
            );

            var exception = assertThrows(
                    ResponseStatusException.class,
                    () -> f.service().refresh(
                            f.refreshToken(),
                            AccountWorld.REAL,
                            f.user().getId()
                    )
            );

            assertEquals(
                    HttpStatus.UNAUTHORIZED,
                    exception.getStatusCode()
            );

            verifyNoInteractions(f.verification());

            status.setRollbackOnly();
        });
    }

    @Test
    void realEnrollmentDeniedEvenWhenEmailEnabled() {

        transaction.executeWithoutResult(status -> {

            Fixture f = createFixture(
                    AccountWorld.VIRTUAL,
                    Role.CUSTOMER,
                    true
            );

            var exception = assertThrows(
                    ResponseStatusException.class,
                    () -> f.service().refresh(
                            f.refreshToken(),
                            AccountWorld.REAL,
                            f.user().getId()
                    )
            );

            assertEquals(
                    HttpStatus.UNAUTHORIZED,
                    exception.getStatusCode()
            );

            assertFalse(Boolean.TRUE.equals(jdbc.queryForObject(
                    """
                    SELECT real_world_enrolled_at IS NOT NULL
                    FROM users
                    WHERE id = ?
                    """,
                    Boolean.class,
                    f.user().getId()
            )));

            verifyNoInteractions(f.verification());

            status.setRollbackOnly();
        });
    }

    @Test
    void staffCannotSwitchToCustomerWorld() {

        transaction.executeWithoutResult(status -> {

            Fixture f = createFixture(
                    AccountWorld.VIRTUAL,
                    Role.RIDER,
                    true
            );

            var exception = assertThrows(
                    ResponseStatusException.class,
                    () -> f.service().refresh(
                            f.refreshToken(),
                            AccountWorld.REAL,
                            f.user().getId()
                    )
            );

            assertEquals(
                    HttpStatus.UNAUTHORIZED,
                    exception.getStatusCode()
            );

            status.setRollbackOnly();
        });
    }
}