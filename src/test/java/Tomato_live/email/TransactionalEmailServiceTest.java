package Tomato_live.email;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TransactionalEmailServiceTest {

    @Test
    void disabledEmailDoesNotCreateJobs() {

        EmailOutboxRepository repository =
                mock(EmailOutboxRepository.class);

        ApplicationEventPublisher events =
                mock(ApplicationEventPublisher.class);

        TransactionalEmailService service =
                new TransactionalEmailService(
                        repository, events, false
                );

        assertFalse(service.enqueueWelcome(
                UUID.randomUUID(),
                "customer@gmail.com",
                "Customer"
        ));

        verifyNoInteractions(repository, events);
    }

    @Test
    void simulatedUsersNeverReceiveWelcomeEmails() {

        EmailOutboxRepository repository =
                mock(EmailOutboxRepository.class);

        ApplicationEventPublisher events =
                mock(ApplicationEventPublisher.class);

        TransactionalEmailService service =
                new TransactionalEmailService(
                        repository, events, true
                );

        assertFalse(service.enqueueWelcome(
                UUID.randomUUID(),
                "rider@tomato.invalid",
                "Demo Rider"
        ));

        verifyNoInteractions(repository, events);
    }

    @Test
    void duplicateJobsDoNotPublishAnotherEvent() {

        EmailOutboxRepository repository =
                mock(EmailOutboxRepository.class);

        ApplicationEventPublisher events =
                mock(ApplicationEventPublisher.class);

        TransactionalEmailService service =
                new TransactionalEmailService(
                        repository, events, true
                );

        UUID user = UUID.randomUUID();

        when(repository.enqueue(
                any(),
                eq("WELCOME:" + user),
                eq("WELCOME"),
                eq(user),
                eq("customer@gmail.com"),
                eq("Customer")
        )).thenReturn(true, false);

        assertTrue(service.enqueueWelcome(
                user, "customer@gmail.com", "Customer"
        ));

        assertFalse(service.enqueueWelcome(
                user, "customer@gmail.com", "Customer"
        ));

        verify(events, times(1)).publishEvent(
                any(TransactionalEmailService.EmailQueued.class)
        );
    }

    @Test
    void emailTemplatesEscapeUserProvidedHtml() {

        EmailTemplates templates = new EmailTemplates();

        EmailOutboxRepository.EmailJob job =
                new EmailOutboxRepository.EmailJob(
                        UUID.randomUUID(),
                        "TEST",
                        "WELCOME",
                        UUID.randomUUID(),
                        "customer@gmail.com",
                        "<script>alert(1)</script>",
                        1,
                        UUID.randomUUID()
                );

        String html = templates.render(job).html();

        assertFalse(html.contains("<script>"));

        assertTrue(html.contains(
                "&lt;script&gt;alert(1)&lt;/script&gt;"
        ));
    }
}