package Tomato_live.integration;

import Tomato_live.email.EmailDailyQuota;
import Tomato_live.email.EmailOutboxRepository;
import Tomato_live.email.EmailVerificationCode;
import Tomato_live.email.EmailVerificationService;
import Tomato_live.email.TransactionalEmailService;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailVerificationIntegrationTest
        extends IntegrationTestConfiguration {

    @Override
    protected String fixtureAccountWorld(String role) {

        return "CUSTOMER".equals(role)
                ? "VIRTUAL"
                : super.fixtureAccountWorld(role);
    }

    private EmailVerificationService service(boolean enabled) {

        String secret = Base64.getEncoder()
                .encodeToString(new byte[32]);

        var codes = new EmailVerificationCode(
                true, true, secret);

        var emails = new TransactionalEmailService(
                new EmailOutboxRepository(jdbc),
                mock(ApplicationEventPublisher.class),
                true
        );

        var quota = mock(EmailDailyQuota.class);

        when(quota.hasCapacity()).thenReturn(true);

        return new EmailVerificationService(
                jdbc, emails, codes, quota, enabled, 10);
    }

    private UUID customer() {

        UUID user = createUser("CUSTOMER");

        jdbc.update("""
                UPDATE users
                SET email = ?,
                    email_verified_at = NULL
                WHERE id = ?
                """, user + "@verification.example", user);

        return user;
    }

    @Test
    void welcomeEmailRequiresNoSignupOtp() {

        transaction.executeWithoutResult(tx -> {

            UUID user = customer();
            var service = service(false);

            assertTrue(service.enqueueRegistrationWelcome(
                    user,
                    user + "@verification.example",
                    "Test Customer"
            ));

            assertEquals(1, jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM email_outbox
                    WHERE reference_id = ?
                      AND template_key = 'WELCOME'
                    """, Integer.class, user));

            assertEquals(0, jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM email_verification_challenges
                    WHERE user_id = ?
                    """, Integer.class, user));

            assertFalse(Boolean.TRUE.equals(
                    jdbc.queryForObject("""
                            SELECT email_verified_at IS NOT NULL
                            FROM users
                            WHERE id = ?
                            """, Boolean.class, user)
            ));

            tx.setRollbackOnly();
        });
    }

    @Test
    void welcomeEmailCannotBeQueuedTwice() {

        transaction.executeWithoutResult(tx -> {

            UUID user = customer();
            var service = service(false);

            service.enqueueRegistrationWelcome(
                    user,
                    user + "@verification.example",
                    "Test Customer"
            );

            service.enqueueRegistrationWelcome(
                    user,
                    user + "@verification.example",
                    "Test Customer"
            );

            assertEquals(1, jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM email_outbox
                    WHERE reference_id = ?
                      AND template_key = 'WELCOME'
                    """, Integer.class, user));

            tx.setRollbackOnly();
        });
    }

    @Test
    void signupOtpServiceIsDisabled() {

        transaction.executeWithoutResult(tx -> {

            UUID user = customer();

            var service = service(false);

            assertEquals(
                    EmailVerificationService.Result.DISABLED,
                    service.requestCode(user)
            );

            assertEquals(
                    EmailVerificationService.Result.DISABLED,
                    service.verify(user, "123456")
            );

            tx.setRollbackOnly();
        });
    }

    @Test
    void welcomeEmailRejectsWrongRecipient() {

        transaction.executeWithoutResult(tx -> {

            UUID user = customer();

            assertFalse(service(false)
                    .enqueueRegistrationWelcome(
                            user,
                            "wrong@verification.example",
                            "Test Customer"
                    ));

            tx.setRollbackOnly();
        });
    }

    @Test
    void disabledCustomerCannotReceiveWelcomeEmail() {

        transaction.executeWithoutResult(tx -> {

            UUID user = customer();

            jdbc.update(
                    "UPDATE users SET enabled = FALSE WHERE id = ?",
                    user
            );

            assertFalse(service(false)
                    .enqueueRegistrationWelcome(
                            user,
                            user + "@verification.example",
                            "Test Customer"
                    ));

            tx.setRollbackOnly();
        });
    }
}