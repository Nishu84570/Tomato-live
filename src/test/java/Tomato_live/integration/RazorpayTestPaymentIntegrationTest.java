package Tomato_live.integration;

import Tomato_live.payment.razorpay.RazorpayTestClient;
import Tomato_live.payment.razorpay.RazorpayTestPaymentService;
import Tomato_live.realworld.RealWorldAccessService;
import Tomato_live.realworld.RealCommerceService;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RazorpayTestPaymentIntegrationTest
        extends IntegrationTestConfiguration {

    private static final long AMOUNT = 25000L;

    private static final String SIGNATURE =
            "a".repeat(64);

    private UUID customerId;
    private UUID restaurantId;
    private UUID orderId;

    private long authVersion;

    private String providerOrderId;
    private String paymentId;

    private Jwt jwt;

    private RazorpayTestClient client;

    private RazorpayTestPaymentService service;

    @BeforeEach
    void setUpPayment() {

        customerId = UUID.randomUUID();
        restaurantId = UUID.randomUUID();
        orderId = UUID.randomUUID();

        providerOrderId = "order_" + randomSuffix();
        paymentId = "pay_" + randomSuffix();

        transaction.executeWithoutResult(status -> {

            jdbc.update("""
                INSERT INTO users (
                    id, name, email, password,
                    role, enabled, account_world,
                    email_verified_at,
                    real_world_enrolled_at
                )
                VALUES (
                    ?, ?, ?, ?, 'CUSTOMER', TRUE,
                    'REAL', clock_timestamp(),
                    clock_timestamp()
                )
                """,
                customerId,
                "Payment Integration Customer",
                customerId + "@tomato.invalid",
                "integration-test-password"
            );

            jdbc.update("""
                INSERT INTO real_restaurants (
                    id, name, description,
                    city, environment, active
                )
                VALUES (?, ?, ?, ?, 'TEST', TRUE)
                """,
                restaurantId,
                "Payment Kitchen " + randomSuffix(),
                "Integration testing only",
                "Test City"
            );

            jdbc.update("""
                INSERT INTO real_orders (
                    id, customer_id, restaurant_id,
                    environment, status, total_paise,
                    idempotency_key, request_hash,
                    fulfillment_status, delivery_address,
                    delivery_city, delivery_pincode
                )
                VALUES (
                    ?, ?, ?, 'TEST',
                    'PAYMENT_PENDING', ?, ?, ?,
                    'AWAITING_PAYMENT',
                    'Demo delivery address', 'Test City', '250001'
                )
                """,
                orderId,
                customerId,
                restaurantId,
                AMOUNT,
                UUID.randomUUID().toString(),
                "a".repeat(64)
            );
        });

        authVersion = jdbc.queryForObject(
                "SELECT auth_version FROM users WHERE id = ?",
                Long.class,
                customerId
        );

        jwt = token(customerId, "REAL");

        client = mock(RazorpayTestClient.class);

        when(client.keyId())
                .thenReturn("rzp_test_Integration123");

        when(client.createOrder(eq(AMOUNT), anyString()))
                .thenAnswer(invocation -> {

                    assertFalse(
                        TransactionSynchronizationManager
                            .isActualTransactionActive(),
                        "Provider request must run outside transaction"
                    );

                    return new RazorpayTestClient.ProviderOrder(
                            providerOrderId,
                            AMOUNT,
                            "INR",
                            "created",
                            invocation.getArgument(1)
                    );
                });

        when(client.verifyCheckoutSignature(
                providerOrderId,
                paymentId,
                SIGNATURE
        )).thenReturn(true);

        when(client.fetchPayment(paymentId))
                .thenAnswer(invocation -> {

                    assertFalse(
                        TransactionSynchronizationManager
                            .isActualTransactionActive()
                    );

                    return capturedPayment(
                            AMOUNT,
                            providerOrderId,
                            true,
                            0L
                    );
                });

        service = new RazorpayTestPaymentService(
                jdbc,
                new DataSourceTransactionManager(
                        jdbc.getDataSource()
                ),
                new RealWorldAccessService(jdbc),
                client,
                true
        );
    }

    @AfterEach
    void cleanUpPayment() {

        transaction.executeWithoutResult(status -> {

            jdbc.update(
                "DELETE FROM razorpay_test_payments WHERE order_id = ?",
                orderId
            );

            jdbc.update(
                "DELETE FROM real_order_items WHERE order_id = ?",
                orderId
            );

            jdbc.update(
                "DELETE FROM real_orders WHERE id = ?",
                orderId
            );

            jdbc.update(
                "DELETE FROM real_restaurants WHERE id = ?",
                restaurantId
            );

            jdbc.update(
                "DELETE FROM users WHERE id = ?",
                customerId
            );
        });
    }

    @Test
    void checkoutUsesStoredAmountAndIsIdempotent() {

        var first = service.checkout(jwt, orderId);
        var second = service.checkout(jwt, orderId);

        assertEquals(AMOUNT, first.amountPaise());
        assertEquals(providerOrderId, first.providerOrderId());
        assertEquals(first.providerOrderId(), second.providerOrderId());

        assertTrue(first.testMode());

        assertEquals("CREATED", paymentStatus());

        assertEquals(
                1,
                jdbc.queryForObject("""
                    SELECT COUNT(*)
                    FROM razorpay_test_payments
                    WHERE order_id = ?
                    """, Integer.class, orderId)
        );

        verify(client, times(1))
                .createOrder(eq(AMOUNT), anyString());
    }

    @Test
    void verifiedPaymentUpdatesOrderAndReplayIsSafe() {

        service.checkout(jwt, orderId);

        service.verify(jwt, orderId, request());

        assertEquals("VERIFIED", paymentStatus());
        assertEquals("TEST_PAYMENT_VERIFIED", orderStatus());
        assertEquals("PLACED", fulfillmentStatus());

        var placementTime = placedAt();
        assertNotNull(placementTime);

        service.verify(jwt, orderId, request());

        assertEquals(placementTime, placedAt());
        verify(client, times(1)).fetchPayment(paymentId);
    }

    @Test
    void invalidSignatureDoesNotFetchPayment() {

        service.checkout(jwt, orderId);

        assertThrows(
                ResponseStatusException.class,
                () -> service.verify(
                        jwt,
                        orderId,
                        new RazorpayTestPaymentService.VerifyRequest(
                                paymentId,
                                "b".repeat(64)
                        )
                )
        );

        verify(client, never()).fetchPayment(anyString());

        assertEquals("PAYMENT_PENDING", orderStatus());
    }

    @Test
    void cannotPlaceWithoutVerifiedProviderPayment() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status ->
                    jdbc.update("""
                        UPDATE real_orders
                        SET status = 'TEST_PAYMENT_VERIFIED',
                            fulfillment_status = 'PLACED',
                            payment_verified_at = clock_timestamp(),
                            placed_at = clock_timestamp()
                        WHERE id = ?
                        """, orderId)
                )
        );

        assertEquals("AWAITING_PAYMENT", fulfillmentStatus());
        assertNull(placedAt());
    }

    @Test
    void legacyPaymentDoesNotStartFulfillment() {

        transaction.executeWithoutResult(status -> {

            jdbc.update(
                "DELETE FROM real_orders WHERE id = ?",
                orderId
            );

            jdbc.update("""
                INSERT INTO real_orders (
                    id, customer_id, restaurant_id,
                    total_paise, idempotency_key, request_hash
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                orderId,
                customerId,
                restaurantId,
                AMOUNT,
                UUID.randomUUID().toString(),
                "b".repeat(64)
            );
        });

        service.checkout(jwt, orderId);
        service.verify(jwt, orderId, request());

        assertEquals("TEST_PAYMENT_VERIFIED", orderStatus());
        assertEquals("LEGACY", fulfillmentStatus());
        assertNull(placedAt());
    }

    @Test
    void addressBackedOrderIsIdempotent() {

        transaction.executeWithoutResult(status -> {

            UUID menuId = UUID.randomUUID();

            jdbc.update("""
                INSERT INTO real_menu_items (
                    id, restaurant_id, name, price_paise, available
                )
                VALUES (?, ?, 'Fixture meal', ?, TRUE)
                """, menuId, restaurantId, AMOUNT);

            var commerce = new RealCommerceService(
                jdbc,
                new RealWorldAccessService(jdbc)
            );

            var items = List.of(
                new RealCommerceService.RequestedItem(menuId, 1)
            );

            var address = new RealCommerceService.DeliveryAddress(
                "Demo house 10",
                "Test City",
                "250001"
            );

            var request = new RealCommerceService.CreateRequest(
                restaurantId,
                items,
                address
            );

            String key = UUID.randomUUID().toString();

            var first = commerce.createOrder(jwt, key, request);
            var replay = commerce.createOrder(jwt, key, request);

            assertEquals(first.id(), replay.id());
            assertEquals(AMOUNT, first.totalPaise());
            assertEquals("AWAITING_PAYMENT", first.fulfillmentStatus());
            assertEquals(address, first.deliveryAddress());
            assertNull(first.placedAt());

            var changedAddress =
                    new RealCommerceService.CreateRequest(
                        restaurantId,
                        items,
                        new RealCommerceService.DeliveryAddress(
                            "Demo house 11",
                            "Test City",
                            "250001"
                        )
                    );

            var conflict = assertThrows(
                ResponseStatusException.class,
                () -> commerce.createOrder(
                    jwt, key, changedAddress
                )
            );

            assertEquals(
                409, conflict.getStatusCode().value()
            );

            var missingAddress =
                new RealCommerceService.CreateRequest(
                    restaurantId, items
                );

            var invalid = assertThrows(
                ResponseStatusException.class,
                () -> commerce.createOrder(
                    jwt,
                    UUID.randomUUID().toString(),
                    missingAddress
                )
            );

            assertEquals(
                400, invalid.getStatusCode().value()
            );

            status.setRollbackOnly();
        });
    }

    private String fulfillmentStatus() {
        return jdbc.queryForObject(
            "SELECT fulfillment_status FROM real_orders WHERE id = ?",
            String.class,
            orderId
        );
    }

    private java.time.OffsetDateTime placedAt() {
        return jdbc.queryForObject(
            "SELECT placed_at FROM real_orders WHERE id = ?",
            (rs, row) -> rs.getObject(
                "placed_at",
                java.time.OffsetDateTime.class
            ),
            orderId
        );
    }

    @Test
    void wrongAmountCannotVerifyPayment() {

        service.checkout(jwt, orderId);

        when(client.fetchPayment(paymentId))
                .thenReturn(capturedPayment(
                        100L,
                        providerOrderId,
                        true,
                        0L
                ));

        assertThrows(
                ResponseStatusException.class,
                () -> service.verify(jwt, orderId, request())
        );

        assertEquals("PAYMENT_PENDING", orderStatus());
        assertNotEquals("VERIFIED", paymentStatus());
    }

    @Test
    void uncapturedPaymentCannotVerifyOrder() {

        service.checkout(jwt, orderId);

        when(client.fetchPayment(paymentId))
                .thenReturn(capturedPayment(
                        AMOUNT,
                        providerOrderId,
                        false,
                        0L
                ));

        assertThrows(
                ResponseStatusException.class,
                () -> service.verify(jwt, orderId, request())
        );

        assertEquals("PAYMENT_PENDING", orderStatus());
    }

    @Test
    void refundedPaymentCannotVerifyOrder() {

        service.checkout(jwt, orderId);

        when(client.fetchPayment(paymentId))
                .thenReturn(capturedPayment(
                        AMOUNT,
                        providerOrderId,
                        true,
                        AMOUNT
                ));

        assertThrows(
                ResponseStatusException.class,
                () -> service.verify(jwt, orderId, request())
        );

        assertEquals("PAYMENT_PENDING", orderStatus());
    }

    @Test
    void mismatchedProviderOrderCannotVerifyPayment() {

        service.checkout(jwt, orderId);

        when(client.fetchPayment(paymentId))
                .thenReturn(capturedPayment(
                        AMOUNT,
                        "order_" + randomSuffix(),
                        true,
                        0L
                ));

        assertThrows(
                ResponseStatusException.class,
                () -> service.verify(jwt, orderId, request())
        );

        assertEquals("PAYMENT_PENDING", orderStatus());
    }

    @Test
    void virtualWorldCannotCreateRealPayment() {

        Jwt virtualToken = token(customerId, "VIRTUAL");

        assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(virtualToken, orderId)
        );

        verify(client, never())
                .createOrder(anyLong(), anyString());
    }

    @Test
    void unrelatedAccountCannotCreatePayment() {

        Jwt unrelatedToken = token(
                UUID.randomUUID(),
                "REAL"
        );

        assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(unrelatedToken, orderId)
        );

        verify(client, never())
                .createOrder(anyLong(), anyString());
    }

    @Test
    void providerFailurePreventsBlindDuplicateCreation() {

        when(client.createOrder(eq(AMOUNT), anyString()))
                .thenThrow(
                    new IllegalStateException("Simulated provider failure")
                );

        assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(jwt, orderId)
        );

        assertEquals("CREATE_UNCERTAIN", paymentStatus());

        assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(jwt, orderId)
        );

        verify(client, times(1))
                .createOrder(eq(AMOUNT), anyString());

        assertEquals("PAYMENT_PENDING", orderStatus());
    }

    @Test
    void concurrentCheckoutCreatesOnlyOneProviderOrder()
            throws Exception {

        CountDownLatch providerStarted = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);

        when(client.createOrder(eq(AMOUNT), anyString()))
                .thenAnswer(invocation -> {

                    assertFalse(
                        TransactionSynchronizationManager
                            .isActualTransactionActive()
                    );

                    providerStarted.countDown();

                    assertTrue(
                        releaseProvider.await(
                            15, TimeUnit.SECONDS
                        )
                    );

                    return new RazorpayTestClient.ProviderOrder(
                            providerOrderId,
                            AMOUNT,
                            "INR",
                            "created",
                            invocation.getArgument(1)
                    );
                });

        ExecutorService executor =
                Executors.newSingleThreadExecutor();

        try {

            var first = executor.submit(
                    () -> service.checkout(jwt, orderId)
            );

            assertTrue(
                    providerStarted.await(10, TimeUnit.SECONDS)
            );

            assertThrows(
                    ResponseStatusException.class,
                    () -> service.checkout(jwt, orderId)
            );

            releaseProvider.countDown();

            assertEquals(
                    providerOrderId,
                    first.get(15, TimeUnit.SECONDS)
                            .providerOrderId()
            );

            verify(client, times(1))
                    .createOrder(eq(AMOUNT), anyString());

            assertEquals("CREATED", paymentStatus());

        } finally {

            releaseProvider.countDown();
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private Jwt token(UUID id, String world) {

        return Jwt.withTokenValue("integration-test-token")
                .header("alg", "HS256")
                .subject(id.toString())
                .claim("role", "CUSTOMER")
                .claim("world", world)
                .claim("av", authVersion)
                .build();
    }

    private RazorpayTestPaymentService.VerifyRequest request() {

        return new RazorpayTestPaymentService.VerifyRequest(
                paymentId,
                SIGNATURE
        );
    }

    private RazorpayTestClient.ProviderPayment capturedPayment(
            long amount,
            String providerOrder,
            boolean captured,
            Long refunded
    ) {

        return new RazorpayTestClient.ProviderPayment(
                paymentId,
                providerOrder,
                amount,
                "INR",
                captured ? "captured" : "authorized",
                captured,
                refunded
        );
    }

    private String paymentStatus() {

        return jdbc.queryForObject(
                """
                SELECT status
                FROM razorpay_test_payments
                WHERE order_id = ?
                """,
                String.class,
                orderId
        );
    }

    private String orderStatus() {

        return jdbc.queryForObject(
                "SELECT status FROM real_orders WHERE id = ?",
                String.class,
                orderId
        );
    }

    private String randomSuffix() {

        return UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 14);
    }
}
