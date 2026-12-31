package Tomato_live.integration;

import Tomato_live.auth.RefreshSessionService;

import Tomato_live.security.AccountAuthVersionValidator;
import Tomato_live.security.JwtConfig;
import Tomato_live.security.JwtService;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import org.springframework.web.server.ResponseStatusException;

import javax.crypto.SecretKey;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountAuthVersionIntegrationTest
        extends IntegrationTestConfiguration {

    private JwtConfig config;
    private SecretKey secret;
    private JwtEncoder encoder;
    private JwtDecoder decoder;
    private JwtService jwtService;

    private UserRepository users;
    private RefreshSessionService refreshService;

    @BeforeEach
    void configureSecurity() {

        config = new JwtConfig();

        byte[] bytes = new byte[32];

        new SecureRandom().nextBytes(bytes);

        secret = config.jwtSecretKey(
                Base64.getEncoder().encodeToString(bytes)
        );

        encoder = config.jwtEncoder(secret);
        jwtService = new JwtService(encoder);

        decoder = config.jwtDecoder(
                secret,
                new AccountAuthVersionValidator(
                        jdbc, true, false
                )
        );

        users = mock(UserRepository.class);

        when(users.findById(any(UUID.class)))
                .thenAnswer(invocation ->
                        Optional.of(load(
                                invocation.getArgument(0)
                        ))
                );

        refreshService = new RefreshSessionService(
                jdbc,
                users,
                jwtService,
                decoder
        );
    }

    private User load(UUID id) {

        return jdbc.queryForObject("""
                SELECT id, name, email, password,
                       role, enabled, auth_version
                FROM users
                WHERE id = ?
                """,
                (rs, row) -> {

                    User user = new User();

                    user.setId(rs.getObject("id", UUID.class));
                    user.setName(rs.getString("name"));
                    user.setEmail(rs.getString("email"));
                    user.setPassword(rs.getString("password"));
                    user.setRole(Role.valueOf(rs.getString("role")));
                    user.setEnabled(rs.getBoolean("enabled"));
                    user.setAuthVersion(rs.getLong("auth_version"));

                    return user;
                },
                id
        );
    }

    private void changePassword(UUID id) {

        jdbc.update("""
                UPDATE users
                SET password = ?,
                    password_changed_at = clock_timestamp()
                WHERE id = ?
                """,
                "test-password-" + UUID.randomUUID(),
                id
        );
    }

    @Test
    void shouldRejectOldJwtAndAcceptNewJwtAfterPasswordChange() {

        UUID account = createUser("CUSTOMER");

        String oldToken = jwtService.generateToken(load(account));

        assertNotNull(decoder.decode(oldToken));

        long initialVersion = load(account).getAuthVersion();

        changePassword(account);

        assertEquals(
                initialVersion + 1,
                load(account).getAuthVersion()
        );

        assertThrows(
                JwtException.class,
                () -> decoder.decode(oldToken)
        );

        String newToken = jwtService.generateToken(load(account));

        assertNotNull(decoder.decode(newToken));
    }

    @Test
    void shouldRejectLegacyTokenWithoutVersionClaim() {

        UUID account = createUser("CUSTOMER");

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("tomato-ai")
                .subject(account.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .claim("role", "CUSTOMER")
                .build();

        String token = encoder.encode(
                JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(),
                        claims
                )
        ).getTokenValue();

        assertThrows(
                JwtException.class,
                () -> decoder.decode(token)
        );
    }

    @Test
    void shouldRejectRefreshSessionAfterAccountVersionChanges() {

        UUID account = createUser("CUSTOMER");

        String token = jwtService.generateToken(load(account));

        var credential = transaction.execute(status ->
                refreshService.create(account, token)
        );

        assertNotNull(credential);

        var initial = transaction.execute(status ->
                refreshService.refresh(credential.token())
        );

        assertNotNull(decoder.decode(initial.response().token()));

        changePassword(account);

        assertThrows(
                ResponseStatusException.class,
                () -> transaction.execute(status ->
                        refreshService.refresh(credential.token())
                )
        );
    }

    @Test
    void shouldRejectLateRefreshSessionCreationAfterPasswordReset() {

        UUID account = createUser("CUSTOMER");

        String oldToken = jwtService.generateToken(load(account));

        Jwt previouslyValidatedToken = decoder.decode(oldToken);

        JwtDecoder mockDecoder = mock(JwtDecoder.class);

        when(mockDecoder.decode(oldToken))
                .thenReturn(previouslyValidatedToken);

        RefreshSessionService racingService =
                new RefreshSessionService(
                        jdbc,
                        users,
                        jwtService,
                        mockDecoder
                );

        // Simulate a password change after token validation,
        // but before creation of the persistent session.

        changePassword(account);

        assertThrows(
                ResponseStatusException.class,
                () -> transaction.execute(status ->
                        racingService.create(account, oldToken)
                )
        );

        assertEquals(0L, jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM auth_refresh_sessions
                WHERE user_id = ?
                """, Long.class, account));
    }

    @Test
    void shouldFailClosedWhenDatabaseIsUnavailable() {

        UUID account = createUser("CUSTOMER");

        Jwt token = decoder.decode(
                jwtService.generateToken(load(account))
        );

        AccountAuthVersionValidator unavailable =
                new AccountAuthVersionValidator(
                        new JdbcTemplate(),
                        true,
                        false
                );

        assertTrue(
                unavailable.validate(token).hasErrors()
        );
    }

    @Test
    void shouldPreserveRiderTokenBehaviourInCustomerOnlyMode() {

        UUID rider = createUser("RIDER");

        String oldToken = jwtService.generateToken(load(rider));

        changePassword(rider);

        // Customer-only mode preserves the simulation path.
        assertNotNull(decoder.decode(oldToken));

        JwtDecoder strictDecoder = config.jwtDecoder(
                secret,
                new AccountAuthVersionValidator(
                        jdbc, true, true
                )
        );

        // All-roles mode also revokes outdated rider JWTs.
        assertThrows(
                JwtException.class,
                () -> strictDecoder.decode(oldToken)
        );
    }

    @Test
    void shouldInvalidateJwtAfterAccountDisableAndReenable() {

        UUID account = createUser("CUSTOMER");

        String oldToken = jwtService.generateToken(load(account));

        long originalVersion = load(account).getAuthVersion();

        jdbc.update("""
                UPDATE users
                SET enabled = FALSE
                WHERE id = ?
                """, account);

        assertThrows(
                JwtException.class,
                () -> decoder.decode(oldToken)
        );

        jdbc.update("""
                UPDATE users
                SET enabled = TRUE
                WHERE id = ?
                """, account);

        assertEquals(
                originalVersion + 2,
                load(account).getAuthVersion()
        );

        assertThrows(
                JwtException.class,
                () -> decoder.decode(oldToken)
        );

        assertNotNull(decoder.decode(
                jwtService.generateToken(load(account))
        ));
    }
}