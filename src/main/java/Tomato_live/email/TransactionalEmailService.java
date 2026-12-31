package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class TransactionalEmailService {

    private final EmailOutboxRepository repository;
    private final ApplicationEventPublisher events;
    private final boolean enabled;

    public TransactionalEmailService(
            EmailOutboxRepository repository,
            ApplicationEventPublisher events,
            @Value("${tomato.email.enabled:false}") boolean enabled
    ) {
        this.repository = repository;
        this.events = events;
        this.enabled = enabled;
    }

    @Transactional
    public boolean enqueueWelcome(
            UUID userId,
            String email,
            String name
    ) {

        return enqueue(
                "WELCOME:" + userId,
                "WELCOME",
                userId,
                email,
                name
        );
    }

    @Transactional
    public boolean enqueueVerification(
            UUID challengeId,
            String email,
            String name
    ) {

        return enqueue(
                "VERIFY_EMAIL:" + challengeId,
                "VERIFY_EMAIL",
                challengeId,
                email,
                name
        );
    }


    @Transactional
    public boolean enqueuePasswordReset(
            UUID challengeId,
            String email,
            String name
    ) {

        return enqueue(
                "PASSWORD_RESET:" + challengeId,
                "PASSWORD_RESET",
                challengeId,
                email,
                name
        );
    }

    @Transactional
    public boolean enqueuePasswordChanged(
            UUID challengeId,
            String email,
            String name
    ) {

        return enqueue(
                "PASSWORD_CHANGED:" + challengeId,
                "PASSWORD_CHANGED",
                challengeId,
                email,
                name
        );
    }
    private boolean enqueue(
            String dedupeKey,
            String templateKey,
            UUID referenceId,
            String email,
            String name
    ) {

        if (!enabled || !isSupportedRecipient(email)) {
            return false;
        }

        UUID jobId = UUID.randomUUID();

        boolean inserted = repository.enqueue(
                jobId,
                dedupeKey,
                templateKey,
                referenceId,
                email.strip().toLowerCase(Locale.ROOT),
                name
        );

        if (inserted) {
            events.publishEvent(new EmailQueued(jobId));
        }

        return inserted;
    }

    public static boolean isSupportedRecipient(String email) {

        if (email == null || email.isBlank()) {
            return false;
        }

        String value = email.strip().toLowerCase(Locale.ROOT);

        return value.contains("@")
                && !value.endsWith(".invalid")
                && !value.endsWith(".test")
                && !value.endsWith("@example.com")
                && !value.endsWith("@example.org")
                && !value.endsWith("@example.net");
    }

    public record EmailQueued(UUID jobId) {
    }
}