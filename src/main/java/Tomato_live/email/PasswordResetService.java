package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class PasswordResetService {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationCode codes;
    private final TransactionalEmailService emails;
    private final EmailDailyQuota quota;
    private final boolean enabled;

    public PasswordResetService(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            EmailVerificationCode codes,
            TransactionalEmailService emails,
            EmailDailyQuota quota,

            @Value("${tomato.email.password-reset-enabled:false}")
            boolean enabled,

            @Value("${tomato.email.enabled:false}")
            boolean emailEnabled
    ) {

        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.codes = codes;
        this.emails = emails;
        this.quota = quota;
        this.enabled = enabled;

        if (enabled && !emailEnabled) {

            throw new IllegalStateException(
                    "Password recovery requires enabled email delivery"
            );
        }
    }

    @Transactional
    public void requestCode(String email) {

        if (!enabled || !quota.hasCapacity()) {
            return;
        }

        Account account = lockAccount(email);

        // Do not reveal whether an account exists.

        if (account == null) {
            return;
        }

        long[] limits = jdbc.queryForObject("""
                SELECT
                    COUNT(*) FILTER (
                        WHERE issued_at > clock_timestamp()
                            - INTERVAL '60 seconds'
                    ) AS recent,

                    COUNT(*) AS daily

                FROM password_reset_challenges

                WHERE user_id = ?
                  AND issued_at > clock_timestamp()
                      - INTERVAL '24 hours'
                """,
                (rs, row) -> new long[]{
                        rs.getLong("recent"),
                        rs.getLong("daily")
                },
                account.id()
        );

        if (limits == null
                || limits[0] > 0
                || limits[1] >= Math.max(1, Math.min(20, passwordResetDailyLimit))) {
            return;
        }

        jdbc.update("""
                UPDATE password_reset_challenges
                SET invalidated_at = clock_timestamp()
                WHERE user_id = ?
                  AND invalidated_at IS NULL
                  AND consumed_at IS NULL
                """,
                account.id()
        );

        UUID challengeId = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO password_reset_challenges (
                    id, user_id, expires_at
                )
                VALUES (
                    ?, ?,
                    clock_timestamp() + INTERVAL '10 minutes'
                )
                """,
                challengeId,
                account.id()
        );

        if (!emails.enqueuePasswordReset(
                challengeId,
                account.email(),
                account.name()
        )) {

            throw new IllegalStateException(
                    "Password reset job could not be queued"
            );
        }
    }

    private static final java.security.SecureRandom RESET_RANDOM =
            new java.security.SecureRandom();

    public record ResetOtpResult(
            String status,
            String resetToken
    ) {}

    public enum ResetGrantResult {
        RESET,
        DISABLED,
        INVALID_PASSWORD,
        SAME_AS_CURRENT_PASSWORD,
        INVALID_OR_EXPIRED
    }

    private record GrantAccount(
            java.util.UUID id,
            String email,
            String name,
            String passwordHash
    ) {}

    private record GrantChallenge(
            java.util.UUID id,
            int attempts,
            boolean consumed,
            boolean invalidated,
            boolean otpLive,
            String hash,
            boolean tokenLive
    ) {}

    @org.springframework.transaction.annotation.Transactional
    public ResetOtpResult verifyOtp(String email, String code) {

        if (!enabled) {
            return new ResetOtpResult("DISABLED", null);
        }

        if (code == null || !code.matches("[0-9]{6}")) {
            return new ResetOtpResult("INVALID_OR_EXPIRED", null);
        }

        var account = lockGrantAccount(email);

        if (account == null) {
            return new ResetOtpResult("INVALID_OR_EXPIRED", null);
        }

        var challenge = latestGrantChallenge(account.id());

        if (challenge == null
                || challenge.consumed()
                || challenge.invalidated()
                || !challenge.otpLive()
                || challenge.attempts() >= 5) {

            return new ResetOtpResult("INVALID_OR_EXPIRED", null);
        }

        if (!codes.matchesReset(
                challenge.id(), account.id(), code
        )) {

            jdbc.update("""
                UPDATE password_reset_challenges
                SET attempt_count = attempt_count + 1,
                    invalidated_at = CASE
                        WHEN attempt_count + 1 >= 5
                        THEN clock_timestamp()
                        ELSE invalidated_at
                    END
                WHERE id = ?
                """, challenge.id());

            return new ResetOtpResult("INVALID_OR_EXPIRED", null);
        }

        byte[] bytes = new byte[32];

        RESET_RANDOM.nextBytes(bytes);

        String token = java.util.Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(bytes);

        int updated = jdbc.update("""
            UPDATE password_reset_challenges
            SET consumed_at = clock_timestamp(),
                reset_token_hash = ?,
                reset_token_expires_at =
                    clock_timestamp() + INTERVAL '10 minutes'
            WHERE id = ?
              AND consumed_at IS NULL
              AND invalidated_at IS NULL
              AND expires_at > clock_timestamp()
            """, grantHash(token), challenge.id());

        if (updated != 1) {
            return new ResetOtpResult("INVALID_OR_EXPIRED", null);
        }

        return new ResetOtpResult("VERIFIED", token);
    }

    @org.springframework.transaction.annotation.Transactional
    public ResetGrantResult confirmReset(
            String email,
            String token,
            String newPassword
    ) {

        if (!enabled) {
            return ResetGrantResult.DISABLED;
        }

        if (newPassword == null
                || newPassword.isBlank()
                || newPassword.length() < 8
                || newPassword.getBytes(
                    java.nio.charset.StandardCharsets.UTF_8
                ).length > 72) {

            return ResetGrantResult.INVALID_PASSWORD;
        }

        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            return ResetGrantResult.INVALID_OR_EXPIRED;
        }

        var account = lockGrantAccount(email);

        if (account == null) {
            return ResetGrantResult.INVALID_OR_EXPIRED;
        }

        var challenge = latestGrantChallenge(account.id());

        if (challenge == null
                || !challenge.consumed()
                || challenge.invalidated()
                || !challenge.tokenLive()
                || challenge.hash() == null) {

            return ResetGrantResult.INVALID_OR_EXPIRED;
        }

        String hash = grantHash(token);

        if (!java.security.MessageDigest.isEqual(
                hash.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                challenge.hash().getBytes(
                    java.nio.charset.StandardCharsets.US_ASCII
                )
        )) {
            return ResetGrantResult.INVALID_OR_EXPIRED;
        }

        if (passwordEncoder.matches(newPassword, account.passwordHash())) {

            return ResetGrantResult.SAME_AS_CURRENT_PASSWORD;
        }

        String encodedPassword = passwordEncoder.encode(newPassword);

        int consumed = jdbc.update("""
            UPDATE password_reset_challenges
            SET reset_token_hash = NULL,
                reset_token_expires_at = NULL,
                reset_completed_at = clock_timestamp()
            WHERE id = ?
              AND reset_token_hash = ?
              AND reset_token_expires_at > clock_timestamp()
              AND reset_completed_at IS NULL
            """, challenge.id(), hash);

        if (consumed != 1) {
            return ResetGrantResult.INVALID_OR_EXPIRED;
        }

        jdbc.update("""
            UPDATE users
            SET password = ?,
                password_changed_at = clock_timestamp()
            WHERE id = ?
            """, encodedPassword, account.id());

        jdbc.update("""
            UPDATE auth_refresh_sessions
            SET revoked_at = clock_timestamp()
            WHERE user_id = ?
              AND revoked_at IS NULL
            """, account.id());

        emails.enqueuePasswordChanged(
                challenge.id(),
                account.email(),
                account.name()
        );

        return ResetGrantResult.RESET;
    }

    private GrantAccount lockGrantAccount(String email) {

        if (email == null || email.isBlank()) {
            return null;
        }

        return jdbc.query("""
            SELECT id, email, name, password
            FROM users
            WHERE email = ?
              AND enabled = TRUE
              AND role = 'CUSTOMER'
            FOR UPDATE
            """,
            (rs, row) -> new GrantAccount(
                    rs.getObject("id", java.util.UUID.class),
                    rs.getString("email"),
                    rs.getString("name"), rs.getString("password")
            ),
            email.strip().toLowerCase(java.util.Locale.ROOT)
        ).stream().findFirst().orElse(null);
    }

    private GrantChallenge latestGrantChallenge(java.util.UUID userId) {

        return jdbc.query("""
            SELECT id,
                   attempt_count,
                   consumed_at IS NOT NULL AS consumed,
                   invalidated_at IS NOT NULL AS invalidated,
                   expires_at > clock_timestamp() AS otp_live,
                   reset_token_hash,
                   reset_token_expires_at > clock_timestamp() AS token_live
            FROM password_reset_challenges
            WHERE user_id = ?
            ORDER BY issued_at DESC, id DESC
            LIMIT 1
            FOR UPDATE
            """,
            (rs, row) -> new GrantChallenge(
                    rs.getObject("id", java.util.UUID.class),
                    rs.getInt("attempt_count"),
                    rs.getBoolean("consumed"),
                    rs.getBoolean("invalidated"),
                    rs.getBoolean("otp_live"),
                    rs.getString("reset_token_hash"),
                    rs.getBoolean("token_live")
            ),
            userId
        ).stream().findFirst().orElse(null);
    }

    private String grantHash(String token) {

        try {
            return java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(
                        java.nio.charset.StandardCharsets.US_ASCII
                    ))
            );
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    @Transactional(readOnly = true)
    public Optional<String> getCodeForDelivery(
            UUID challengeId,
            String recipient
    ) {

        if (!enabled) {
            return Optional.empty();
        }

        List<UUID> users = jdbc.query("""
                SELECT c.user_id
                FROM password_reset_challenges c
                JOIN users u ON u.id = c.user_id
                WHERE c.id = ?
                  AND u.email = ?
                  AND u.enabled = TRUE
                  AND c.consumed_at IS NULL
                  AND c.invalidated_at IS NULL
                  AND c.expires_at > clock_timestamp()
                  AND c.attempt_count < 5
                """,
                (rs, row) -> rs.getObject("user_id", UUID.class),
                challengeId,
                recipient
        );

        if (users.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(
                codes.generateReset(challengeId, users.getFirst())
        );
    }

    private Account lockAccount(String email) {

        if (email == null || email.isBlank()) {
            return null;
        }

        List<Account> accounts = jdbc.query("""
                SELECT id, email, name
                FROM users
                WHERE email = ?
                  AND enabled = TRUE
                  AND role = 'CUSTOMER'
                FOR UPDATE
                """,
                (rs, row) -> new Account(
                        rs.getObject("id", UUID.class),
                        rs.getString("email"),
                        rs.getString("name")
                ),
                email.strip().toLowerCase(Locale.ROOT)
        );

        return accounts.isEmpty()
                ? null
                : accounts.getFirst();
    }

    private record Account(
            UUID id,
            String email,
            String name
    ) {
    }

    private record Challenge(
            UUID id,
            int attempts,
            boolean active
    ) {
    }

    public enum Result {
        DISABLED,
        INVALID_PASSWORD,
        INVALID_OR_EXPIRED,
        RESET
    }

    @org.springframework.beans.factory.annotation.Value(
        "${tomato.email.password-reset-daily-limit:5}"
    )
    private int passwordResetDailyLimit = 5;
}
