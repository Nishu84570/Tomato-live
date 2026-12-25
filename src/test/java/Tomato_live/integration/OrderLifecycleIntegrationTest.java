package Tomato_live.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "EVAL_CONTRACT_TEST_ENABLED",
        matches = "true"
)
class OrderLifecycleIntegrationTest {

    private EvaluationApiClient api;

    @BeforeEach
    void setUp() {

        api = new EvaluationApiClient();
    }

    // ==========================================
    // ORDER CREATION
    // ==========================================

    @Test
    void shouldCreateOrderWithPendingPayment()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        JsonNode order = api.getOrder(
                orderId,
                scenario.customer()
        );

        assertEquals(
                "PLACED",
                order.path("status").asText()
        );

        assertEquals(
                "PENDING",
                order.path("payment_status").asText()
        );
    }

    // ==========================================
    // ORDER IDEMPOTENCY
    // ==========================================

    @Test
    void shouldReturnSameOrderForIdempotentRequest()
            throws Exception {

        Scenario scenario = createScenario(0);

        String payload = api.orderPayload(
                scenario.restaurant().id()
        );

        String key = UUID.randomUUID().toString();

        JsonNode first = api.expectJson(
                api.createOrder(
                        payload,
                        key,
                        scenario.customer()
                ),
                201
        );

        JsonNode second = api.expectJson(
                api.createOrder(
                        payload,
                        key,
                        scenario.customer()
                ),
                200
        );

        assertEquals(
                first.path("id").asText(),
                second.path("id").asText()
        );
    }

    // ==========================================
    // PAYMENT REQUIRED BEFORE ACCEPTANCE
    // ==========================================

    @Test
    void shouldPreventAcceptanceBeforePayment()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        var response = api.updateStatus(
                orderId,
                "ACCEPTED",
                scenario.restaurant()
        );

        assertEquals(
                409,
                response.statusCode()
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "PLACED"
        );
    }

    // ==========================================
    // SIGNED PAYMENT WEBHOOK
    // ==========================================

    @Test
    void shouldProcessSignedPayment()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        pay(orderId);

        JsonNode order = api.getOrder(
                orderId,
                scenario.customer()
        );

        assertEquals(
                "SUCCEEDED",
                order.path("payment_status").asText()
        );
    }

    // ==========================================
    // PAYMENT WEBHOOK REPLAY PROTECTION
    // ==========================================

    @Test
    void shouldHandleRepeatedPaymentWebhook()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        String payload = api.paymentPayload(
                orderId,
                "evt_" + UUID.randomUUID()
        );

        // First payment must succeed.

        var firstResponse =
                api.sendSignedPayment(payload);

        assertEquals(
                200,
                firstResponse.statusCode()
        );

        JsonNode beforeReplay = api.getOrder(
                orderId,
                scenario.customer()
        );

        assertEquals(
                "SUCCEEDED",
                beforeReplay.path("payment_status")
                        .asText()
        );

        assertEquals(
                "PLACED",
                beforeReplay.path("status").asText()
        );

        JsonNode paidAt =
                beforeReplay.path("paid_at");

        assertFalse(paidAt.isMissingNode());
        assertFalse(paidAt.isNull());

        // Replaying the same event must be rejected.

        var replayResponse =
                api.sendSignedPayment(payload);

        assertEquals(
                409,
                replayResponse.statusCode(),
                "Duplicate payment webhook must be rejected"
        );

        JsonNode afterReplay = api.getOrder(
                orderId,
                scenario.customer()
        );

        // Original payment must remain successful.

        assertEquals(
                "SUCCEEDED",
                afterReplay.path("payment_status")
                        .asText()
        );

        // Replay must not change the order status.

        assertEquals(
                "PLACED",
                afterReplay.path("status").asText()
        );

        // Original payment timestamp must not change.

        assertEquals(
                beforeReplay.path("paid_at"),
                afterReplay.path("paid_at")
        );

        // Original order amount must not change.

        assertEquals(
                beforeReplay.path("total"),
                afterReplay.path("total")
        );

        // Original order identity must remain unchanged.

        assertEquals(
                beforeReplay.path("id"),
                afterReplay.path("id")
        );
    }

    // ==========================================
    // ILLEGAL ORDER STATE TRANSITION
    // ==========================================

    @Test
    void shouldPreventIllegalStatusTransition()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        pay(orderId);

        var response = api.updateStatus(
                orderId,
                "READY",
                scenario.restaurant()
        );

        assertEquals(
                409,
                response.statusCode()
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "PLACED"
        );
    }

    // ==========================================
    // CUSTOMER ORDER ISOLATION
    // ==========================================

    @Test
    void shouldPreventOtherCustomerFromReadingOrder()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        JsonNode actors =
                api.createActors(0, 0, 1, 1);

        var anotherCustomer = api.actor(
                actors,
                "customers",
                0
        );

        var response = api.get(
                "/api/orders/" + orderId,
                anotherCustomer.token()
        );

        assertEquals(
                403,
                response.statusCode()
        );
    }

    // ==========================================
    // ORDER CANCELLATION
    // ==========================================

    @Test
    void shouldAllowCancellationBeforeAcceptance()
            throws Exception {

        Scenario scenario = createScenario(0);

        UUID orderId = createOrder(scenario);

        api.expectJson(
                api.updateStatus(
                        orderId,
                        "CANCELLED",
                        scenario.customer()
                ),
                200
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "CANCELLED"
        );
    }

    // ==========================================
    // COMPLETE DELIVERY LIFECYCLE
    // ==========================================

    @Test
    @Timeout(120)
    void shouldCompleteEntireDeliveryLifecycle()
            throws Exception {

        Scenario scenario = createScenario(1);

        UUID orderId = createOrder(scenario);

        var rider = scenario.rider();

        api.pingRider(rider);

        // Step 1: Process payment.

        pay(orderId);

        // Step 2: Restaurant accepts order.

        api.expectJson(
                api.updateStatus(
                        orderId,
                        "ACCEPTED",
                        scenario.restaurant()
                ),
                200
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "ACCEPTED"
        );

        // Step 3: Food preparation completes.

        api.expectJson(
                api.updateStatus(
                        orderId,
                        "READY",
                        scenario.restaurant()
                ),
                200
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "READY"
        );

        // Step 4: Wait for actual dispatch worker.

        String offerId = waitForOffer(
                rider,
                orderId,
                Duration.ofSeconds(60)
        );

        // Step 5: Rider accepts offer.

        JsonNode assigned = api.expectJson(
                api.acceptOffer(
                        rider,
                        offerId
                ),
                200
        );

        assertEquals(
                rider.id().toString(),
                assigned.path("rider_id").asText()
        );

        // Step 6: Rider picks up order.

        api.expectJson(
                api.updateStatus(
                        orderId,
                        "PICKED_UP",
                        rider
                ),
                200
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "PICKED_UP"
        );

        // Step 7: Rider delivers order.

        api.expectJson(
                api.updateStatus(
                        orderId,
                        "DELIVERED",
                        rider
                ),
                200
        );

        assertStatus(
                orderId,
                scenario.customer(),
                "DELIVERED"
        );

        // Step 8: Support must use actual order data.

        String question = """
                {
                    "question": "Where is my order?",
                    "order_id": "%s"
                }
                """.formatted(orderId);

        JsonNode support = api.expectJson(
                api.post(
                        "/api/support/ask",
                        question,
                        scenario.customer().token()
                ),
                200
        );

        assertEquals(
                "DELIVERED",
                support.path("status").asText()
        );

        assertFalse(
                support.path("answer")
                        .asText()
                        .isBlank()
        );

        assertTrue(
                support.path("tools_used").isArray()
        );

        assertTrue(
                support.path("tools_used").size() > 0
        );
    }

    // ==========================================
    // RIDER OFFER POLLING
    // ==========================================

    private String waitForOffer(
            EvaluationApiClient.Actor rider,
            UUID orderId,
            Duration timeout
    ) throws Exception {

        Instant deadline =
                Instant.now().plus(timeout);

        Instant nextHeartbeat = Instant.EPOCH;

        while (Instant.now().isBefore(deadline)) {

            if (!Instant.now().isBefore(nextHeartbeat)) {

                api.pingRider(rider);

                nextHeartbeat =
                        Instant.now().plusSeconds(5);
            }

            JsonNode offers = api.getOffers(rider);

            for (JsonNode offer : offers) {

                if (orderId.toString().equals(
                        offer.path("order_id").asText()
                )) {

                    String offerId =
                            offer.path("offer_id").asText();

                    assertFalse(offerId.isBlank());

                    return offerId;
                }
            }

            Thread.sleep(500);
        }

        throw new AssertionError(
                "Expected rider offer was not received "
                        + "before timeout"
        );
    }

    // ==========================================
    // PAYMENT HELPER
    // ==========================================

    private void pay(UUID orderId)
            throws Exception {

        String payload = api.paymentPayload(
                orderId,
                "evt_" + UUID.randomUUID()
        );

        assertEquals(
                200,
                api.sendSignedPayment(payload)
                        .statusCode()
        );
    }

    // ==========================================
    // ORDER CREATION HELPER
    // ==========================================

    private UUID createOrder(Scenario scenario)
            throws Exception {

        JsonNode order = api.expectJson(
                api.createOrder(
                        api.orderPayload(
                                scenario.restaurant().id()
                        ),
                        UUID.randomUUID().toString(),
                        scenario.customer()
                ),
                201
        );

        return UUID.fromString(
                order.path("id").asText()
        );
    }

    // ==========================================
    // TEST ACTOR PROVISIONING
    // ==========================================

    private Scenario createScenario(int riders)
            throws Exception {

        JsonNode actors = api.createActors(
                riders,
                1,
                1,
                1
        );

        return new Scenario(

                api.actor(
                        actors,
                        "customers",
                        0
                ),

                api.actor(
                        actors,
                        "restaurants",
                        0
                ),

                riders == 0
                        ? null
                        : api.actor(
                                actors,
                                "riders",
                                0
                        )
        );
    }

    // ==========================================
    // ORDER STATUS ASSERTION
    // ==========================================

    private void assertStatus(
            UUID orderId,
            EvaluationApiClient.Actor customer,
            String expectedStatus
    ) throws Exception {

        JsonNode order = api.getOrder(
                orderId,
                customer
        );

        assertEquals(
                expectedStatus,
                order.path("status").asText()
        );
    }

    // ==========================================
    // TEST SCENARIO
    // ==========================================

    private record Scenario(

            EvaluationApiClient.Actor customer,

            EvaluationApiClient.Actor restaurant,

            EvaluationApiClient.Actor rider

    ) {
    }
}