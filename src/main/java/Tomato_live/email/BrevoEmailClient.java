package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Component
@ConditionalOnProperty(
        name = "tomato.email.enabled",
        havingValue = "true"
)
public class BrevoEmailClient {

    private final RestClient client;
    private final String senderAddress;
    private final String senderName;

    public BrevoEmailClient(
            @Value("${tomato.email.api-key:}") String apiKey,
            @Value("${tomato.email.sender-address:}") String senderAddress,
            @Value("${tomato.email.sender-name:Tomato Live}") String senderName
    ) {

        if (apiKey.isBlank() || senderAddress.isBlank()) {
            throw new IllegalStateException(
                    "Email API key and sender address are required"
            );
        }

        this.senderAddress = senderAddress.strip();
        this.senderName = senderName;

        String normalizedKey = apiKey.strip();

        if (normalizedKey.isBlank()
                || normalizedKey.chars().anyMatch(
                        c -> c <= 32 || c >= 127
                )) {

            throw new IllegalStateException(
                    "Brevo API key contains invalid characters"
            );
        }

        SimpleClientHttpRequestFactory factory =
                new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));

        this.client = RestClient.builder()
                .baseUrl("https://api.brevo.com")
                .requestFactory(factory)
                .defaultHeader("api-key", normalizedKey)
                .build();
    }

    public String send(
            UUID jobId,
            String recipientEmail,
            String recipientName,
            String subject,
            String html
    ) {

        Map<String, Object> payload = Map.of(
                "sender", Map.of(
                        "email", senderAddress,
                        "name", senderName
                ),
                "to", List.of(
                        Map.of(
                                "email", recipientEmail,
                                "name", recipientName
                        )
                ),
                "subject", subject,
                "htmlContent", html,
                "headers", Map.of(
                        "idempotencyKey", jobId.toString()
                )
        );

        try {

            Map<?, ?> response = client.post()
                    .uri("/v3/smtp/email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(Map.class);

            if (response != null
                    && response.get("messageId") instanceof String id
                    && !id.isBlank()) {

                return id;
            }

            throw new EmailSendException(
                    "MISSING_PROVIDER_RECEIPT", true
            );

        } catch (RestClientResponseException exception) {

            int status = exception.getStatusCode().value();

            String body = exception.getResponseBodyAsString()
                    .toLowerCase(Locale.ROOT);

            if (body.contains("duplicate_parameter")
                    && body.contains("idempotency")
                    && body.contains("already")) {

                return "idempotent:" + jobId;
            }

            boolean retryable = status == 408
                    || status == 429
                    || status >= 500;

            throw new EmailSendException(
                    "PROVIDER_HTTP_" + status,
                    retryable
            );

        } catch (RestClientException exception) {

            throw new EmailSendException(
                    "PROVIDER_CONNECTION_FAILURE", true
            );
        }
    }

    public static class EmailSendException extends RuntimeException {

        private final String errorCode;
        private final boolean retryable;

        public EmailSendException(
                String errorCode,
                boolean retryable
        ) {
            super(errorCode);
            this.errorCode = errorCode;
            this.retryable = retryable;
        }

        public String errorCode() {
            return errorCode;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}