package Tomato_live.integration;

import Tomato_live.email.EmailOutboxRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmailOutboxIntegrationTest
        extends IntegrationTestConfiguration {

    private EmailOutboxRepository repository;

    @BeforeEach
    void initializeRepository() {

        cleanup();

        Long existing = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM email_outbox
                WHERE status IN ('PENDING', 'PROCESSING')
                """,
                Long.class
        );

        assertEquals(0L, existing.longValue());

        repository = new EmailOutboxRepository(jdbc);
    }

    @AfterEach
    void cleanup() {

        jdbc.update("""
                DELETE FROM email_outbox
                WHERE dedupe_key LIKE 'TEST_EMAIL:%'
                """);
    }

    private UUID createJob() {

        UUID id = UUID.randomUUID();

        assertTrue(enqueueVerifiedWelcomeFixture(
                id,
                "TEST_EMAIL:" + id,
                "WELCOME",
                UUID.randomUUID(),
                "customer@example.com",
                "Test Customer"
        ));

        return id;
    }

    @Test
    void duplicateJobsAreRejected() {

        UUID id = createJob();

        assertFalse(enqueueVerifiedWelcomeFixture(
                UUID.randomUUID(),
                "TEST_EMAIL:" + id,
                "WELCOME",
                UUID.randomUUID(),
                "customer@example.com",
                "Test Customer"
        ));
    }

    @Test
    void claimedJobCannotBeClaimedTwice() {

        UUID id = createJob();

        var jobs = repository.claim(3, 120);

        assertEquals(1, jobs.size());
        assertEquals(id, jobs.getFirst().id());

        assertTrue(repository.claim(3, 120).isEmpty());
    }

    @Test
    void concurrentWorkersDoNotClaimSameJob()
            throws Exception {

        UUID id = createJob();

        List<Integer> results = runConcurrently(
                List.of(
                        () -> repository.claim(1, 120).size(),
                        () -> repository.claim(1, 120).size()
                )
        );

        assertEquals(
                1,
                results.stream()
                        .mapToInt(Integer::intValue)
                        .sum()
        );

        assertEquals(
                "PROCESSING",
                jdbc.queryForObject(
                        "SELECT status FROM email_outbox WHERE id = ?",
                        String.class,
                        id
                )
        );
    }

    @Test
    void expiredLeaseCanBeRecoveredSafely() {

        UUID id = createJob();

        var first = repository.claim(1, 120).getFirst();

        jdbc.update("""
                UPDATE email_outbox
                SET lease_until = clock_timestamp()
                    - INTERVAL '1 second'
                WHERE id = ?
                """,
                id
        );

        var second = repository.claim(1, 120).getFirst();

        assertEquals(id, second.id());
        assertNotEquals(first.leaseToken(), second.leaseToken());

        assertFalse(repository.markSent(
                id,
                first.leaseToken(),
                "stale-receipt"
        ));

        assertTrue(repository.markSent(
                id,
                second.leaseToken(),
                "valid-receipt"
        ));
    }

    @Test
    void retryLimitMovesJobToDeadState() {

        UUID id = createJob();

        var job = repository.claim(1, 120).getFirst();

        assertTrue(repository.markFailed(
                id,
                job.leaseToken(),
                1,
                10,
                "TEST_ERROR"
        ));

        assertEquals(
                "DEAD",
                jdbc.queryForObject(
                        "SELECT status FROM email_outbox WHERE id = ?",
                        String.class,
                        id
                )
        );

        assertTrue(repository.claim(1, 120).isEmpty());
    }

    // Verified Real World users belonging only to this test.
    private final java.util.Set<UUID> outboxFixtureUsers =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private boolean enqueueVerifiedWelcomeFixture(
            UUID jobId,
            String dedupeKey,
            String templateKey,
            UUID referenceId,
            String recipientEmail,
            String recipientName
    ) {

        if (!"WELCOME".equals(templateKey)) {
            throw new IllegalArgumentException(
                    "Expected WELCOME template for outbox fixture"
            );
        }

        String fixtureEmail =
                "outbox-fixture-" + referenceId + "@tomato.invalid";

        int inserted = jdbc.update("""
                INSERT INTO users (
                    id,
                    name,
                    email,
                    password,
                    role,
                    enabled,
                    account_world,
                    email_verified_at,
                    real_world_enrolled_at
                )
                VALUES (
                    ?, ?, ?, ?,
                    'CUSTOMER',
                    TRUE,
                    'REAL',
                    clock_timestamp(),
                    clock_timestamp()
                )
                ON CONFLICT (id) DO NOTHING
                """,
                referenceId,
                recipientName,
                fixtureEmail,
                "not-a-login-password"
        );

        if (inserted == 1) {

            outboxFixtureUsers.add(referenceId);

        } else if (!outboxFixtureUsers.contains(referenceId)) {

            throw new IllegalStateException(
                    "Outbox test reference belongs to an unrelated user"
            );
        }

        return repository.enqueue(
                jobId,
                dedupeKey,
                templateKey,
                referenceId,
                fixtureEmail,
                recipientName
        );
    }

    @org.junit.jupiter.api.AfterEach
    void removeVerifiedOutboxFixtures() {

        for (UUID userId : outboxFixtureUsers) {

            jdbc.update("""
                    DELETE FROM email_outbox
                    WHERE reference_id = ?
                    """,
                    userId
            );

            jdbc.update("""
                    DELETE FROM users
                    WHERE id = ?
                    """,
                    userId
            );
        }

        outboxFixtureUsers.clear();
    }
}