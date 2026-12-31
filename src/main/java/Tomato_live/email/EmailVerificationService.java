package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EmailVerificationService {

    @Transactional
    public boolean enqueueRegistrationWelcome(
            java.util.UUID userId,
            String email,
            String name
    ) {
        return emails.enqueueWelcome(userId, email, name);
    }

    private final JdbcTemplate jdbc;
    private final TransactionalEmailService emails;
    private final EmailVerificationCode codes;
    private final EmailDailyQuota dailyQuota;
    private final boolean enabled;
    private final int dailyLimit;

    public EmailVerificationService(
            JdbcTemplate jdbc,
            TransactionalEmailService emails,
            EmailVerificationCode codes,
            EmailDailyQuota dailyQuota,

            @Value("${tomato.email.verification-enabled:false}")
            boolean enabled,

            @Value("${tomato.email.verification-daily-limit:10}")
            int dailyLimit
    ) {

        this.jdbc = jdbc;
        this.emails = emails;
        this.codes = codes;
        this.dailyQuota = dailyQuota;
        this.enabled = enabled;
        this.dailyLimit = Math.max(1, Math.min(dailyLimit, 20));
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Transactional(readOnly = true)
    public boolean isVerified(UUID userId) {

        return Boolean.TRUE.equals(
                jdbc.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM users
                            WHERE id = ?
                              AND email_verified_at IS NOT NULL
                  AND (account_world = 'REAL' OR real_world_enrolled_at IS NOT NULL)
                        )
                        """,
                        Boolean.class,
                        userId
                )
        );
    }

    @Transactional
    public Result requestCode(UUID userId) {

        if (!enabled) {
            return Result.DISABLED;
        }

        Account account = lockAccount(userId);

        if (account == null
                || !TransactionalEmailService.isSupportedRecipient(
                        account.email()
                )) {

            return Result.UNAVAILABLE;
        }

        if (account.verified()) {
            return Result.ALREADY_VERIFIED;
        }

        Long recent = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM email_verification_challenges
                WHERE user_id = ?
                  AND issued_at > clock_timestamp()
                      - INTERVAL '60 seconds'
                """,
                Long.class,
                userId
        );

        if (recent != null && recent > 0) {
            return Result.COOLDOWN;
        }

        Long daily = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM email_verification_challenges
                WHERE user_id = ?
                  AND issued_at > clock_timestamp()
                      - INTERVAL '24 hours'
                """,
                Long.class,
                userId
        );

        if (daily != null && daily >= dailyLimit) {
            return Result.DAILY_LIMIT;
        }

        if (!dailyQuota.hasCapacity()) {
            return Result.QUOTA_EXHAUSTED;
        }

        jdbc.update("""
                UPDATE email_verification_challenges
                SET invalidated_at = clock_timestamp()
                WHERE user_id = ?
                  AND invalidated_at IS NULL
                  AND consumed_at IS NULL
                """,
                userId
        );

        UUID challengeId = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO email_verification_challenges (
                    id, user_id, expires_at
                )
                VALUES (
                    ?, ?,
                    clock_timestamp() + INTERVAL '10 minutes'
                )
                """,
                challengeId,
                userId
        );

        if (!emails.enqueueVerification(
                challengeId,
                account.email(),
                account.name()
        )) {

            throw new IllegalStateException(
                    "Verification email could not be queued"
            );
        }

        return Result.QUEUED;
    }

    @Transactional
    public Result verify(
            UUID userId,
            String suppliedCode
    ) {

        if (!enabled) {
            return Result.DISABLED;
        }

        Account account = lockAccount(userId);

        if (account == null) {
            return Result.UNAVAILABLE;
        }

        if (account.verified()) {
            return Result.ALREADY_VERIFIED;
        }

        List<Challenge> challenges = jdbc.query("""
                SELECT
                    id,
                    attempt_count,
                    expires_at > clock_timestamp() AS active
                FROM email_verification_challenges
                WHERE user_id = ?
                  AND consumed_at IS NULL
                  AND invalidated_at IS NULL
                FOR UPDATE
                """,
                (rs, row) -> new Challenge(
                        rs.getObject("id", UUID.class),
                        rs.getInt("attempt_count"),
                        rs.getBoolean("active")
                ),
                userId
        );

        if (challenges.isEmpty()) {
            return Result.EXPIRED;
        }

        Challenge challenge = challenges.getFirst();

        if (!challenge.active()) {
            return Result.EXPIRED;
        }

        if (challenge.attempts() >= 5) {
            return Result.LOCKED;
        }

        if (!codes.matches(
                challenge.id(),
                userId,
                suppliedCode
        )) {

            jdbc.update("""
                    UPDATE email_verification_challenges
                    SET attempt_count = attempt_count + 1
                    WHERE id = ?
                    """,
                    challenge.id()
            );

            return challenge.attempts() >= 4
                    ? Result.LOCKED
                    : Result.INVALID_CODE;
        }

        jdbc.update("""
                UPDATE email_verification_challenges
                SET consumed_at = clock_timestamp()
                WHERE id = ?
                """,
                challenge.id()
        );

        jdbc.update("""
                UPDATE users
                SET email_verified_at = clock_timestamp()
                WHERE id = ?
                """,
                userId
        );

        emails.enqueueWelcome(
                userId,
                account.email(),
                account.name()
        );

        return Result.VERIFIED;
    }

    @Transactional(readOnly = true)
    public Optional<String> getCodeForDelivery(
            UUID challengeId,
            String recipientEmail
    ) {

        if (!enabled) {
            return Optional.empty();
        }

        List<UUID> users = jdbc.query("""
                SELECT c.user_id
                FROM email_verification_challenges c
                JOIN users u ON u.id = c.user_id
                WHERE c.id = ?
                  AND u.email = ?
                  AND u.enabled = TRUE
                  AND (u.account_world = 'REAL' OR u.real_world_enrolled_at IS NOT NULL)
                  AND u.email_verified_at IS NULL
                  AND c.consumed_at IS NULL
                  AND c.invalidated_at IS NULL
                  AND c.expires_at > clock_timestamp()
                  AND c.attempt_count < 5
                """,
                (rs, row) -> rs.getObject("user_id", UUID.class),
                challengeId,
                recipientEmail
        );

        if (users.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(
                codes.generate(challengeId, users.getFirst())
        );
    }

    private Account lockAccount(UUID userId) {

        List<Account> accounts = jdbc.query("""
                SELECT
                    email,
                    name,
                    email_verified_at IS NOT NULL AS verified
                FROM users
                WHERE id = ?
                  AND role = 'CUSTOMER'
                  AND (account_world = 'REAL' OR real_world_enrolled_at IS NOT NULL)
                  AND enabled = TRUE
                FOR UPDATE
                """,
                (rs, row) -> new Account(
                        rs.getString("email"),
                        rs.getString("name"),
                        rs.getBoolean("verified")
                ),
                userId
        );

        return accounts.isEmpty()
                ? null
                : accounts.getFirst();
    }

    private record Account(
            String email,
            String name,
            boolean verified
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
        UNAVAILABLE,
        ALREADY_VERIFIED,
        COOLDOWN,
        DAILY_LIMIT,
        QUOTA_EXHAUSTED,
        QUEUED,
        EXPIRED,
        LOCKED,
        INVALID_CODE,
        VERIFIED
    }
}
