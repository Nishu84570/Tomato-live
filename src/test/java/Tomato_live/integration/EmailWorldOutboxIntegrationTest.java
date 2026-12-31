package Tomato_live.integration;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EmailWorldOutboxIntegrationTest
        extends IntegrationTestConfiguration {

    private UUID createAccount(String world) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO users (
                    id, name, email, password,
                    role, enabled, account_world
                )
                VALUES (?, ?, ?, ?, 'CUSTOMER', TRUE, ?)
                """,
                id,
                "Email World Test",
                email(id),
                "test-password",
                world
        );

        return id;
    }

    private String email(UUID id) {
        return "world-test-" + id + "@tomato.invalid";
    }

    private int enqueue(
            String template,
            UUID referenceId,
            String recipient
    ) {

        UUID jobId = UUID.randomUUID();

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
                """,
                jobId,
                "WORLD_TEST:" + jobId,
                template,
                referenceId,
                recipient,
                "Email World Test"
        );
    }

    @Test
    void virtualWelcomeIsAccepted() {

        transaction.executeWithoutResult(status -> {

            UUID user = createAccount("VIRTUAL");

            assertEquals(
                    1,
                    enqueue("WELCOME", user, email(user))
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void realWelcomeIsAllowed() {

        transaction.executeWithoutResult(status -> {

            UUID user = createAccount("REAL");

            assertEquals(
                    1,
                    enqueue("WELCOME", user, email(user))
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void wrongRecipientIsRejected() {

        transaction.executeWithoutResult(status -> {

            UUID first = createAccount("REAL");
            UUID second = createAccount("REAL");

            assertEquals(
                    0,
                    enqueue("WELCOME", first, email(second))
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void unsupportedTemplateIsRejected() {

        transaction.executeWithoutResult(status -> {

            UUID user = createAccount("REAL");

            assertEquals(
                    0,
                    enqueue("UNKNOWN", user, email(user))
            );

            status.setRollbackOnly();
        });
    }
}
