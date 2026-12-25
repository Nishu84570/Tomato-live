package Tomato_live.payment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class WebhookSignatureVerifierTest {

    private static final String TEST_SECRET =
            "unit-test-webhook-secret";

    private WebhookSignatureVerifier verifier;

    private byte[] rawBody;

    @BeforeEach
    void setUp() {

        verifier =
                new WebhookSignatureVerifier(TEST_SECRET);

        rawBody = """
                {
                  "id": "evt_test_001",
                  "type": "payment.succeeded",
                  "data": {
                    "order_id": "123e4567-e89b-12d3-a456-426614174000",
                    "amount": 250.00
                  }
                }
                """.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void shouldAcceptValidSignature() throws Exception {

        long timestamp =
                Instant.now().getEpochSecond();

        String header = createSignatureHeader(
                timestamp,
                rawBody,
                TEST_SECRET
        );

        long verifiedTimestamp =
                verifier.verifySignature(header, rawBody);

        assertEquals(
                timestamp,
                verifiedTimestamp
        );
    }

    @Test
    void shouldRejectIncorrectSecret() throws Exception {

        String header = createSignatureHeader(
                Instant.now().getEpochSecond(),
                rawBody,
                "incorrect-secret"
        );

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectTamperedPaymentAmount() throws Exception {

        String header = createSignatureHeader(
                Instant.now().getEpochSecond(),
                rawBody,
                TEST_SECRET
        );

        byte[] modifiedBody =
                new String(
                        rawBody,
                        StandardCharsets.UTF_8
                )
                .replace("250.00", "1.00")
                .getBytes(StandardCharsets.UTF_8);

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        modifiedBody
                )
        );
    }

    @Test
    void shouldRejectModifiedRawBody() throws Exception {

        String header = createSignatureHeader(
                Instant.now().getEpochSecond(),
                rawBody,
                TEST_SECRET
        );

        byte[] modifiedBody =
                new String(
                        rawBody,
                        StandardCharsets.UTF_8
                )
                .strip()
                .getBytes(StandardCharsets.UTF_8);

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        modifiedBody
                )
        );
    }

    @Test
    void shouldRejectOldTimestamp() throws Exception {

        long oldTimestamp =
                Instant.now()
                        .minusSeconds(600)
                        .getEpochSecond();

        String header = createSignatureHeader(
                oldTimestamp,
                rawBody,
                TEST_SECRET
        );

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectFutureTimestamp() throws Exception {

        long futureTimestamp =
                Instant.now()
                        .plusSeconds(600)
                        .getEpochSecond();

        String header = createSignatureHeader(
                futureTimestamp,
                rawBody,
                TEST_SECRET
        );

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectMissingSignatureHeader() {

        assertUnauthorized(
                () -> verifier.verifySignature(
                        null,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectEmptySignatureHeader() {

        assertUnauthorized(
                () -> verifier.verifySignature(
                        "",
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectMalformedSignature() {

        String header =
                "t=" + Instant.now().getEpochSecond()
                        + ",v1=invalid-signature";

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectMissingTimestamp() {

        String header =
                "v1=" + "a".repeat(64);

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectMissingSignatureValue() {

        String header =
                "t=" + Instant.now().getEpochSecond();

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectDuplicateTimestamp() throws Exception {

        long timestamp =
                Instant.now().getEpochSecond();

        String header = createSignatureHeader(
                timestamp,
                rawBody,
                TEST_SECRET
        );

        String duplicateHeader =
                header + ",t=" + timestamp;

        assertUnauthorized(
                () -> verifier.verifySignature(
                        duplicateHeader,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectDuplicateSignature() throws Exception {

        String header = createSignatureHeader(
                Instant.now().getEpochSecond(),
                rawBody,
                TEST_SECRET
        );

        String duplicateHeader =
                header + ",v1=" + "a".repeat(64);

        assertUnauthorized(
                () -> verifier.verifySignature(
                        duplicateHeader,
                        rawBody
                )
        );
    }

    @Test
    void shouldRejectWebhookWhenSecretIsNotConfigured() {

        WebhookSignatureVerifier unconfiguredVerifier =
                new WebhookSignatureVerifier("");

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> unconfiguredVerifier.verifySignature(
                                "invalid-header",
                                rawBody
                        )
                );

        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRejectTimestampOverflow() {

        String header =
                "t=9999999999999999999,v1="
                        + "a".repeat(64);

        assertUnauthorized(
                () -> verifier.verifySignature(
                        header,
                        rawBody
                )
        );
    }

    private String createSignatureHeader(
            long timestamp,
            byte[] body,
            String secret
    ) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        SecretKeySpec secretKey =
                new SecretKeySpec(
                        secret.getBytes(StandardCharsets.UTF_8),
                        "HmacSHA256"
                );

        mac.init(secretKey);

        mac.update(
                (timestamp + ".")
                        .getBytes(StandardCharsets.UTF_8)
        );

        byte[] signature = mac.doFinal(body);

        return "t=" + timestamp
                + ",v1="
                + HexFormat.of().formatHex(signature);
    }

    private void assertUnauthorized(
            org.junit.jupiter.api.function.Executable executable
    ) {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        executable
                );

        assertEquals(
                HttpStatus.UNAUTHORIZED,
                exception.getStatusCode()
        );
    }
}