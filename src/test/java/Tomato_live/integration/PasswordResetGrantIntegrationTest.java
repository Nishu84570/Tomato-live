package Tomato_live.integration;

import Tomato_live.email.EmailDailyQuota;
import Tomato_live.email.EmailVerificationCode;
import Tomato_live.email.PasswordResetService;
import Tomato_live.email.TransactionalEmailService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordResetGrantIntegrationTest
        extends IntegrationTestConfiguration {

    @Override
    protected String fixtureAccountWorld(String role) {

        return "CUSTOMER".equals(role)
                ? "VIRTUAL"
                : super.fixtureAccountWorld(role);
    }


    private static final String OLD_PASSWORD = "OriginalPassword123";
    private static final String NEW_PASSWORD = "ReplacementPassword456";
    private static final String OTP = "123456";

    private PasswordResetService service;
    private BCryptPasswordEncoder encoder;
    private TransactionalEmailService emails;

    private record Account(UUID id, String email) {}

    @BeforeEach
    void setup() {

        encoder = new BCryptPasswordEncoder(4);

        emails = mock(TransactionalEmailService.class);

        when(emails.enqueuePasswordReset(
                any(UUID.class),
                anyString(),
                anyString()
        )).thenReturn(true);

        EmailVerificationCode codes =
                mock(EmailVerificationCode.class);

        EmailDailyQuota quota =
                mock(EmailDailyQuota.class);

        when(quota.hasCapacity()).thenReturn(true);

        when(codes.matchesReset(
                any(UUID.class),
                any(UUID.class),
                eq(OTP)
        )).thenReturn(true);

        service = new PasswordResetService(
                jdbc,
                encoder,
                codes,
                emails,
                quota,
                true,
                true
        );
    }

    private Account account() {

        UUID id = createUser("CUSTOMER");

        String email = "reset-test-" + id + "@example.com";

        jdbc.update("""
                UPDATE users
                SET email = ?,
                    email_verified_at = NULL,
                    password = ?
                WHERE id = ?
                """,
                email,
                encoder.encode(OLD_PASSWORD),
                id
        );

        return new Account(id, email);
    }

    private UUID issue(Account account) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO password_reset_challenges (
                    id,
                    user_id,
                    issued_at,
                    expires_at,
                    attempt_count
                )
                VALUES (
                    ?, ?,
                    clock_timestamp(),
                    clock_timestamp() + INTERVAL '10 minutes',
                    0
                )
                """, id, account.id());

        return id;
    }

    private String verify(Account account) {

        var result = transaction.execute(status ->
                service.verifyOtp(account.email(), OTP)
        );

        assertEquals("VERIFIED", result.status());
        assertNotNull(result.resetToken());

        return result.resetToken();
    }

    private String password(Account account) {

        return jdbc.queryForObject("""
                SELECT password FROM users WHERE id = ?
                """, String.class, account.id());
    }

    @Test
    void shouldRejectOtpAfterFiveWrongAttempts() {

        Account account = account();
        UUID challenge = issue(account);

        for (int i = 0; i < 5; i++) {

            var result = transaction.execute(status ->
                    service.verifyOtp(account.email(), "000000")
            );

            assertEquals("INVALID_OR_EXPIRED", result.status());
        }

        var correct = transaction.execute(status ->
                service.verifyOtp(account.email(), OTP)
        );

        assertEquals("INVALID_OR_EXPIRED", correct.status());

        assertEquals(5, jdbc.queryForObject("""
                SELECT attempt_count
                FROM password_reset_challenges
                WHERE id = ?
                """, Integer.class, challenge));
    }

    @Test
    void shouldConsumeOtpAndStoreOnlyTokenHash() {

        Account account = account();
        UUID challenge = issue(account);

        String token = verify(account);

        String hash = jdbc.queryForObject("""
                SELECT reset_token_hash
                FROM password_reset_challenges
                WHERE id = ?
                """, String.class, challenge);

        assertNotEquals(token, hash);
        assertTrue(hash.matches("[a-f0-9]{64}"));

        var replay = transaction.execute(status ->
                service.verifyOtp(account.email(), OTP)
        );

        assertEquals("INVALID_OR_EXPIRED", replay.status());

        assertTrue(encoder.matches(
                OLD_PASSWORD, password(account)
        ));
    }

    @Test
    void shouldRejectResetWithoutVerifiedOtp() {

        Account account = account();
        issue(account);

        var result = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        "A".repeat(43),
                        NEW_PASSWORD
                )
        );

        assertEquals("INVALID_OR_EXPIRED", result.name());

        assertTrue(encoder.matches(
                OLD_PASSWORD, password(account)
        ));
    }

    @Test
    void shouldRejectCurrentPasswordAndThenAllowNewPassword() {

        Account account = account();
        UUID challenge = issue(account);

        String token = verify(account);

        UUID refreshSession = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO auth_refresh_sessions (
                    id,
                    user_id,
                    token_hash,
                    expires_at,
                    absolute_expires_at
                )
                VALUES (
                    ?, ?, ?,
                    clock_timestamp() + INTERVAL '1 hour',
                    clock_timestamp() + INTERVAL '1 day'
                )
                """,
                refreshSession,
                account.id(),
                UUID.randomUUID().toString()
        );

        var same = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        token,
                        OLD_PASSWORD
                )
        );

        assertEquals("SAME_AS_CURRENT_PASSWORD", same.name());

        var changed = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        token,
                        NEW_PASSWORD
                )
        );

        assertEquals("RESET", changed.name());

        assertTrue(encoder.matches(
                NEW_PASSWORD, password(account)
        ));

        assertFalse(encoder.matches(
                OLD_PASSWORD, password(account)
        ));

        assertEquals(Boolean.TRUE, jdbc.queryForObject("""
                SELECT revoked_at IS NOT NULL
                FROM auth_refresh_sessions
                WHERE id = ?
                """, Boolean.class, refreshSession));

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM notifications
                WHERE recipient_id = ?
                  AND notification_type = 'PASSWORD_CHANGED'
                """, Long.class, account.id()));

        org.mockito.Mockito.verify(emails, times(1)).enqueuePasswordChanged(
                eq(challenge),
                eq(account.email()),
                anyString()
        );

        var replay = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        token,
                        "AnotherPassword789"
                )
        );

        assertEquals("INVALID_OR_EXPIRED", replay.name());
    }

    @Test
    void shouldRejectExpiredResetToken() {

        Account account = account();
        UUID challenge = issue(account);

        String token = verify(account);

        jdbc.update("""
                UPDATE password_reset_challenges
                SET reset_token_expires_at =
                    clock_timestamp() - INTERVAL '1 second'
                WHERE id = ?
                """, challenge);

        var result = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        token,
                        NEW_PASSWORD
                )
        );

        assertEquals("INVALID_OR_EXPIRED", result.name());
    }

    @Test
    void shouldPreventConcurrentResetTokenReuse() throws Exception {

        Account account = account();
        issue(account);

        String token = verify(account);

        List<String> results = runConcurrently(List.of(

                () -> transaction.execute(status ->
                        service.confirmReset(
                                account.email(),
                                token,
                                NEW_PASSWORD
                        ).name()
                ),

                () -> transaction.execute(status ->
                        service.confirmReset(
                                account.email(),
                                token,
                                "DifferentPassword789"
                        ).name()
                )

        ));

        assertEquals(1L, results.stream()
                .filter("RESET"::equals)
                .count());

        assertEquals(1L, results.stream()
                .filter("INVALID_OR_EXPIRED"::equals)
                .count());
    }

    @Test
    void shouldInvalidateOldGrantWhenNewChallengeExists() {

        Account account = account();

        issue(account);
        String token = verify(account);

        issue(account);

        var result = transaction.execute(status ->
                service.confirmReset(
                        account.email(),
                        token,
                        NEW_PASSWORD
                )
        );

        assertEquals("INVALID_OR_EXPIRED", result.name());
    }

    @Test
    void shouldEnforceDailyLimitSeparatelyForEachAccount() {

        Account first = account();
        Account second = account();

        for (int i = 2; i <= 6; i++) {

            jdbc.update("""
                INSERT INTO password_reset_challenges (
                    id,
                    user_id,
                    issued_at,
                    expires_at,
                    attempt_count,
                    invalidated_at
                )
                VALUES (
                    ?, ?,
                    clock_timestamp() -
                        (? * INTERVAL '1 minute'),
                    clock_timestamp() + INTERVAL '5 minutes',
                    0,
                    clock_timestamp()
                )
                """,
                UUID.randomUUID(),
                first.id(),
                i
            );
        }

        transaction.executeWithoutResult(status ->
                service.requestCode(first.email())
        );

        transaction.executeWithoutResult(status ->
                service.requestCode(second.email())
        );

        assertEquals(5L, jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM password_reset_challenges
                WHERE user_id = ?
                """, Long.class, first.id()));

        assertEquals(1L, jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM password_reset_challenges
                WHERE user_id = ?
                """, Long.class, second.id()));
    }
}