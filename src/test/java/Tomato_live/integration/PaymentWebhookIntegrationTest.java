package Tomato_live.integration;

import Tomato_live.payment.WebhookSignatureVerifier;

import org.junit.jupiter.api.Test;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaymentWebhookIntegrationTest
        extends IntegrationTestConfiguration {

    private static final String SECRET =
            "integration-test-secret";

    private final WebhookSignatureVerifier verifier =
            new WebhookSignatureVerifier(SECRET);

    @Test
    void shouldVerifySignedPaymentEvent()
            throws Exception {

        UUID order = newPlacedOrder();

        String eventId = newEventId();

        byte[] body = createBody(eventId, order);

        long timestamp = Instant.now().getEpochSecond();

        String signature = sign(timestamp, body);

        long verifiedTimestamp =
                verifier.verifySignature(signature, body);

        assertEquals(timestamp, verifiedTimestamp);

        recordPayment(
                eventId,
                order,
                body,
                verifiedTimestamp
        );

        assertEquals(1L, countPayments(order));

        assertEquals("SUCCEEDED", paymentStatus(order));
    }

    @Test
    void shouldRejectTamperedWebhook()
            throws Exception {

        UUID order = newPlacedOrder();

        String eventId = newEventId();

        byte[] body = createBody(eventId, order);

        long timestamp = Instant.now().getEpochSecond();

        String signature = sign(timestamp, body);

        byte[] tamperedBody =
                new String(body, StandardCharsets.UTF_8)
                        .replace("250.00", "1.00")
                        .getBytes(StandardCharsets.UTF_8);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> verifier.verifySignature(
                                signature,
                                tamperedBody
                        )
                );

        assertEquals(
                HttpStatus.UNAUTHORIZED,
                exception.getStatusCode()
        );

        assertEquals(0L, countPayments(order));

        assertEquals("PENDING", paymentStatus(order));
    }

    @Test
    void shouldPreventDuplicateEventId()
            throws Exception {

        UUID firstOrder = newPlacedOrder();

        UUID secondOrder = newPlacedOrder();

        String eventId = newEventId();

        long timestamp = Instant.now().getEpochSecond();

        recordPayment(
                eventId,
                firstOrder,
                createBody(eventId, firstOrder),
                timestamp
        );

        assertThrows(
                DuplicateKeyException.class,
                () -> recordPayment(
                        eventId,
                        secondOrder,
                        createBody(eventId, secondOrder),
                        timestamp
                )
        );

        assertEquals(1L, countPayments(firstOrder));

        assertEquals(0L, countPayments(secondOrder));

        assertEquals(
                "PENDING",
                paymentStatus(secondOrder)
        );
    }

    @Test
    void shouldPreventTwoPaymentsForSameOrder()
            throws Exception {

        UUID order = newPlacedOrder();

        String firstEvent = newEventId();

        String secondEvent = newEventId();

        long timestamp = Instant.now().getEpochSecond();

        recordPayment(
                firstEvent,
                order,
                createBody(firstEvent, order),
                timestamp
        );

        assertThrows(
                DuplicateKeyException.class,
                () -> recordPayment(
                        secondEvent,
                        order,
                        createBody(secondEvent, order),
                        timestamp
                )
        );

        assertEquals(1L, countPayments(order));
    }

    @Test
    void shouldPreventConcurrentDuplicatePayments()
            throws Exception {

        UUID order = newPlacedOrder();

        List<Boolean> results = runConcurrently(
                List.of(
                        () -> attemptPayment(order),
                        () -> attemptPayment(order)
                )
        );

        assertEquals(
                1L,
                results.stream()
                        .filter(Boolean.TRUE::equals)
                        .count()
        );

        assertEquals(1L, countPayments(order));

        assertEquals("SUCCEEDED", paymentStatus(order));
    }

    @Test
    void shouldRollbackPaymentWhenTransactionFails() {

        UUID order = newPlacedOrder();

        String eventId = newEventId();

        byte[] body = createBody(eventId, order);

        assertThrows(
                IllegalStateException.class,
                () -> transaction.executeWithoutResult(
                        status -> {

                            recordPayment(
                                    eventId,
                                    order,
                                    body,
                                    Instant.now().getEpochSecond()
                            );

                            throw new IllegalStateException(
                                    "Simulated payment failure"
                            );
                        }
                )
        );

        assertEquals(0L, countPayments(order));

        assertEquals("PENDING", paymentStatus(order));
    }

    private boolean attemptPayment(UUID order) {

        String eventId = newEventId();

        try {

            recordPayment(
                    eventId,
                    order,
                    createBody(eventId, order),
                    Instant.now().getEpochSecond()
            );

            return true;

        } catch (DuplicateKeyException exception) {

            return false;
        }
    }

    // Test-only database transaction helper.
    // This is not a replacement for PaymentService.

    private void recordPayment(
            String eventId,
            UUID orderId,
            byte[] body,
            long timestamp
    ) {

        transaction.executeWithoutResult(status -> {

            jdbc.update(
                    """
                    INSERT INTO payment_webhook_events (
                        event_id,
                        event_type,
                        order_id,
                        amount,
                        payload_hash,
                        signature_timestamp,
                        processed_at
                    )
                    VALUES (
                        ?, 'payment.succeeded',
                        ?, ?, ?, ?, NOW()
                    )
                    """,
                    eventId,
                    orderId,
                    new BigDecimal("250.00"),
                    sha256(body),
                    timestamp
            );

            int updated = jdbc.update(
                    """
                    UPDATE orders
                    SET payment_status = 'SUCCEEDED',
                        paid_at = clock_timestamp(),
                        updated_at = clock_timestamp(),
                        version = version + 1
                    WHERE id = ?
                      AND status = 'PLACED'
                      AND payment_status = 'PENDING'
                    """,
                    orderId
            );

            if (updated != 1) {

                throw new IllegalStateException(
                        "Order payment update failed"
                );
            }
        });
    }

    private byte[] createBody(
            String eventId,
            UUID orderId
    ) {

        String json = """
                {
                    "id": "%s",
                    "type": "payment.succeeded",
                    "data": {
                        "order_id": "%s",
                        "amount": 250.00
                    }
                }
                """.formatted(eventId, orderId);

        return json.getBytes(StandardCharsets.UTF_8);
    }

    private String sign(
            long timestamp,
            byte[] body
    ) throws Exception {

        Mac mac = Mac.getInstance("HmacSHA256");

        mac.init(
                new SecretKeySpec(
                        SECRET.getBytes(StandardCharsets.UTF_8),
                        "HmacSHA256"
                )
        );

        mac.update(
                (timestamp + ".")
                        .getBytes(StandardCharsets.UTF_8)
        );

        return "t=" + timestamp
                + ",v1="
                + HexFormat.of().formatHex(
                        mac.doFinal(body)
                );
    }

    private String sha256(byte[] body) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(body)
            );

        } catch (Exception exception) {

            throw new IllegalStateException(exception);
        }
    }

    private long countPayments(UUID order) {

        return jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM payment_webhook_events
                WHERE order_id = ?
                """,
                Long.class,
                order
        );
    }

    private String paymentStatus(UUID order) {

        return jdbc.queryForObject(
                """
                SELECT payment_status
                FROM orders
                WHERE id = ?
                """,
                String.class,
                order
        );
    }

    private UUID newPlacedOrder() {

        return createOrder(
                createCustomer(),
                createRestaurant(),
                UUID.randomUUID().toString(),
                false
        );
    }

    private String newEventId() {

        return "evt_test_" + UUID.randomUUID();
    }
}