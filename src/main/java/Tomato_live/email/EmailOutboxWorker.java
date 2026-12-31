package Tomato_live.email;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(
        name = "tomato.email.enabled",
        havingValue = "true"
)
public class EmailOutboxWorker {

    private static final Logger log =
            LoggerFactory.getLogger(EmailOutboxWorker.class);

    private static final int BATCH_SIZE = 3;
    private static final int LEASE_SECONDS = 120;

    private final EmailOutboxRepository repository;
    private final BrevoEmailClient client;
    private final EmailTemplates templates;
    private final EmailDailyQuota dailyQuota;
    private final int maxAttempts;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final AtomicBoolean requested =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofPlatform()
                            .name("tomato-email-worker")
                            .daemon(true)
                            .factory()
            );

    public EmailOutboxWorker(
            EmailOutboxRepository repository,
            BrevoEmailClient client,
            EmailTemplates templates,
            EmailDailyQuota dailyQuota,
            @Value("${tomato.email.max-attempts:5}") int maxAttempts
    ) {
        this.repository = repository;
        this.client = client;
        this.templates = templates;
        this.dailyQuota = dailyQuota;
        this.maxAttempts = Math.max(1, Math.min(maxAttempts, 10));
    }

    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void onEmailQueued(
            TransactionalEmailService.EmailQueued event
    ) {
        signal();
    }

    @Scheduled(
            fixedDelayString =
                    "${tomato.email.recovery-interval-ms:60000}",
            initialDelay = 10000
    )
    public void recoverPendingEmails() {
        signal();
    }

    private void signal() {

        requested.set(true);

        if (executor.isShutdown()) {
            return;
        }

        if (running.compareAndSet(false, true)) {

            try {
                executor.execute(this::drain);

            } catch (RuntimeException exception) {
                running.set(false);
                log.warn("Email worker scheduling failed");
            }
        }
    }

    private void drain() {

        try {

            do {

                requested.set(false);

                for (int batch = 0; batch < 10; batch++) {

                    List<EmailOutboxRepository.EmailJob> jobs =
                            repository.claim(BATCH_SIZE, LEASE_SECONDS);

                    if (jobs.isEmpty()) {
                        break;
                    }

                    for (var job : jobs) {
                        sendOne(job);
                    }

                    if (jobs.size() < BATCH_SIZE) {
                        break;
                    }
                }

            } while (requested.get() && !executor.isShutdown());

        } catch (RuntimeException exception) {

            log.warn(
                    "Email outbox processing failed: {}",
                    exception.getClass().getSimpleName()
            );

        } finally {

            running.set(false);

            if (requested.get() && !executor.isShutdown()) {
                signal();
            }
        }
    }

    private void sendOne(
            EmailOutboxRepository.EmailJob job
    ) {

        if (job.attemptCount() > maxAttempts) {

            repository.markFailed(
                    job.id(),
                    job.leaseToken(),
                    maxAttempts,
                    0,
                    "ATTEMPTS_EXHAUSTED"
            );

            return;
        }

        final String receipt;
        boolean rendered = false;

        try {

            EmailTemplates.EmailContent content =
                    templates.render(job);

            rendered = true;

            if (!dailyQuota.tryReserve()) {

                if ("VERIFY_EMAIL".equals(job.templateKey())
                        || "PASSWORD_RESET".equals(job.templateKey())) {

                    repository.markFailed(
                            job.id(),
                            job.leaseToken(),
                            job.attemptCount(),
                            0,
                            "DAILY_EMAIL_QUOTA"
                    );

                } else {

                    repository.deferForQuota(
                            job.id(),
                            job.leaseToken()
                    );
                }

                return;
            }

            receipt = client.send(
                    job.id(),
                    job.recipientEmail(),
                    job.recipientName(),
                    content.subject(),
                    content.html()
            );

        } catch (BrevoEmailClient.EmailSendException exception) {

            int delaySeconds = Math.min(
                    300,
                    15 * (1 << Math.min(job.attemptCount() - 1, 5))
            );

            repository.markFailed(
                    job.id(),
                    job.leaseToken(),
                    exception.retryable()
                            ? maxAttempts
                            : job.attemptCount(),
                    delaySeconds,
                    exception.errorCode()
            );

            return;

        } catch (IllegalArgumentException exception) {

            log.warn(
                    "Email failure at stage={}, type={}, stack={}",
                    rendered ? "PROVIDER_REQUEST" : "TEMPLATE_RENDER",
                    exception.getClass().getSimpleName(),
                    java.util.Arrays.toString(
                            java.util.Arrays.copyOf(
                                    exception.getStackTrace(),
                                    Math.min(6, exception.getStackTrace().length)
                            )
                    )
            );

            repository.markFailed(
                    job.id(),
                    job.leaseToken(),
                    job.attemptCount(),
                    0,
                    rendered ? "PROVIDER_REQUEST_INVALID" : "TEMPLATE_RENDER_FAILED"
            );

            return;
        }

        if (repository.markSent(
                job.id(),
                job.leaseToken(),
                receipt
        )) {

            log.info("Transactional email accepted by provider");
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}