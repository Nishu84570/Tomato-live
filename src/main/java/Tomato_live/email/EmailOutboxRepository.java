package Tomato_live.email;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class EmailOutboxRepository {

    private final JdbcTemplate jdbc;

    public EmailOutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean enqueue(
            UUID id,
            String dedupeKey,
            String templateKey,
            UUID referenceId,
            String recipientEmail,
            String recipientName
    ) {

        return jdbc.update("""
                INSERT INTO email_outbox (
                    id,
                    dedupe_key,
                    template_key,
                    reference_id,
                    recipient_email,
                    recipient_name
                )
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (dedupe_key) DO NOTHING
                """,
                id,
                dedupeKey,
                templateKey,
                referenceId,
                recipientEmail,
                recipientName
        ) == 1;
    }

    public List<EmailJob> claim(
            int batchSize,
            int leaseSeconds
    ) {

        UUID leaseToken = UUID.randomUUID();

        return jdbc.query("""
                WITH candidates AS (
                    SELECT id
                    FROM email_outbox
                    WHERE (
                        status = 'PENDING'
                        AND available_at <= clock_timestamp()
                    )
                    OR (
                        status = 'PROCESSING'
                        AND lease_until <= clock_timestamp()
                    )
                    ORDER BY available_at, id
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                )
                UPDATE email_outbox e
                SET status = 'PROCESSING',
                    attempt_count = e.attempt_count + 1,
                    lease_token = ?,
                    lease_until = clock_timestamp()
                        + (? * INTERVAL '1 second'),
                    updated_at = clock_timestamp()
                FROM candidates c
                WHERE e.id = c.id
                RETURNING
                    e.id,
                    e.dedupe_key,
                    e.template_key,
                    e.reference_id,
                    e.recipient_email,
                    e.recipient_name,
                    e.attempt_count,
                    e.lease_token
                """,
                (rs, rowNum) -> new EmailJob(
                        rs.getObject("id", UUID.class),
                        rs.getString("dedupe_key"),
                        rs.getString("template_key"),
                        rs.getObject("reference_id", UUID.class),
                        rs.getString("recipient_email"),
                        rs.getString("recipient_name"),
                        rs.getInt("attempt_count"),
                        rs.getObject("lease_token", UUID.class)
                ),
                Math.max(1, Math.min(batchSize, 50)),
                leaseToken,
                Math.max(30, leaseSeconds)
        );
    }

    public boolean markSent(
            UUID id,
            UUID leaseToken,
            String providerMessageId
    ) {

        return jdbc.update("""
                UPDATE email_outbox
                SET status = 'SENT',
                    sent_at = clock_timestamp(),
                    updated_at = clock_timestamp(),
                    provider_message_id = ?,
                    last_error_code = NULL,
                    lease_token = NULL,
                    lease_until = NULL
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND lease_token = ?
                """,
                providerMessageId,
                id,
                leaseToken
        ) == 1;
    }

    public boolean markFailed(
            UUID id,
            UUID leaseToken,
            int maxAttempts,
            int retryDelaySeconds,
            String errorCode
    ) {

        return jdbc.update("""
                UPDATE email_outbox
                SET status = CASE
                        WHEN attempt_count >= ? THEN 'DEAD'
                        ELSE 'PENDING'
                    END,
                    available_at = clock_timestamp()
                        + (? * INTERVAL '1 second'),
                    last_error_code = ?,
                    updated_at = clock_timestamp(),
                    lease_token = NULL,
                    lease_until = NULL
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND lease_token = ?
                """,
                maxAttempts,
                retryDelaySeconds,
                errorCode,
                id,
                leaseToken
        ) == 1;
    }


    public boolean deferForQuota(
            UUID id,
            UUID leaseToken
    ) {

        return jdbc.update("""
                UPDATE email_outbox
                SET status = 'PENDING',
                    available_at = clock_timestamp()
                        + INTERVAL '1 hour',
                    attempt_count = GREATEST(attempt_count - 1, 0),
                    updated_at = clock_timestamp(),
                    last_error_code = 'DAILY_EMAIL_QUOTA',
                    lease_token = NULL,
                    lease_until = NULL
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND lease_token = ?
                """,
                id,
                leaseToken
        ) == 1;
    }
    public record EmailJob(
            UUID id,
            String dedupeKey,
            String templateKey,
            UUID referenceId,
            String recipientEmail,
            String recipientName,
            int attemptCount,
            UUID leaseToken
    ) {
    }
}