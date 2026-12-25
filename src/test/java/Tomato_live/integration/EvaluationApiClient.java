package Tomato_live.integration;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;

import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class EvaluationApiClient {

    private static final JsonMapper MAPPER =
            JsonMapper.builder().build();

    private static final String WEBHOOK_SECRET =
            "whsec_aiopen_r2_test";

    // ==========================================
    // GEOGRAPHICAL TEST ISOLATION
    // ==========================================

    private static final List<TestLocation> TEST_LOCATIONS =
            generateTestLocations();

    private static final AtomicInteger NEXT_LOCATION =
            new AtomicInteger(0);

    private final HttpClient client;

    private final URI baseUri;

    private final TestLocation location;

    // ==========================================
    // CONSTRUCTOR
    // ==========================================

    EvaluationApiClient() {

        baseUri = URI.create(
                System.getenv().getOrDefault(
                        "EVAL_TEST_BASE_URL",
                        "http://localhost:8081"
                )
        );

        String host = baseUri.getHost();

        if (!"http".equalsIgnoreCase(baseUri.getScheme())
                || host == null
                || !(
                    host.equals("localhost")
                    || host.equals("127.0.0.1")
                )
                || baseUri.getPort() != 8081
                || baseUri.getUserInfo() != null
                || baseUri.getQuery() != null
                || baseUri.getFragment() != null) {

            throw new IllegalArgumentException(
                    "Evaluation tests require localhost:8081"
            );
        }

        location = allocateTestLocation();

        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    // ==========================================
    // GENERATE ISOLATED TEST LOCATIONS
    // ==========================================

    private static List<TestLocation> generateTestLocations() {

        List<TestLocation> locations = new ArrayList<>();

        for (int row = 0; row < 50; row++) {

            for (int column = 0; column < 60; column++) {

                double latitude =
                        8.0 + row * 0.5;

                double longitude =
                        65.0 + column * 0.5;

                locations.add(
                        new TestLocation(
                                latitude,
                                longitude
                        )
                );
            }
        }

        Collections.shuffle(locations);

        return List.copyOf(locations);
    }

    // ==========================================
    // ALLOCATE UNIQUE LOCATION PER TEST CLIENT
    // ==========================================

    private static TestLocation allocateTestLocation() {

        int index = NEXT_LOCATION.getAndIncrement();

        if (index >= TEST_LOCATIONS.size()) {

            throw new IllegalStateException(
                    "All isolated test locations are exhausted"
            );
        }

        return TEST_LOCATIONS.get(index);
    }

    // ==========================================
    // EVALUATION ACTOR PROVISIONING
    // ==========================================

    JsonNode createActors(
            int riders,
            int restaurants,
            int customers,
            int capacity
    ) throws Exception {

        String body = MAPPER.writeValueAsString(
                Map.of(
                        "riders", riders,
                        "restaurants", restaurants,
                        "customers", customers,
                        "rider_capacity", capacity,
                        "near", Map.of(
                                "lat", location.latitude(),
                                "lng", location.longitude()
                        )
                )
        );

        return expectJson(
                post(
                        "/api/eval/actors",
                        body,
                        null
                ),
                200
        );
    }

    // ==========================================
    // EXTRACT ACTOR
    // ==========================================

    Actor actor(
            JsonNode actors,
            String category,
            int index
    ) {

        JsonNode node = actors.path(category).get(index);

        assertNotNull(node);

        UUID id = UUID.fromString(
                node.path("id").asText()
        );

        String token = node.path("token").asText();

        assertFalse(token.isBlank());

        return new Actor(id, token);
    }

    // ==========================================
    // ORDER PAYLOAD
    // ==========================================

    String orderPayload(UUID restaurantId)
            throws Exception {

        return MAPPER.writeValueAsString(
                Map.of(
                        "restaurant_id",
                        restaurantId.toString(),

                        "total", 250.00,

                        "description",
                        "Automated evaluation order",

                        "delivery_lat",
                        location.latitude() + 0.0055,

                        "delivery_lng",
                        location.longitude() + 0.0036
                )
        );
    }

    // ==========================================
    // CREATE ORDER
    // ==========================================

    HttpResponse<String> createOrder(
            String payload,
            String idempotencyKey,
            Actor customer
    ) throws Exception {

        return send(
                "POST",
                "/api/orders",
                payload,
                customer.token(),
                Map.of(
                        "Idempotency-Key",
                        idempotencyKey
                )
        );
    }

    // ==========================================
    // GET ORDER
    // ==========================================

    JsonNode getOrder(
            UUID orderId,
            Actor actor
    ) throws Exception {

        return expectJson(
                get(
                        "/api/orders/" + orderId,
                        actor.token()
                ),
                200
        );
    }

    // ==========================================
    // UPDATE ORDER STATUS
    // ==========================================

    HttpResponse<String> updateStatus(
            UUID orderId,
            String status,
            Actor actor
    ) throws Exception {

        String body = MAPPER.writeValueAsString(
                Map.of("status", status)
        );

        return post(
                "/api/orders/" + orderId + "/status",
                body,
                actor.token()
        );
    }

    // ==========================================
    // RIDER LOCATION HEARTBEAT
    // ==========================================

    void pingRider(Actor rider)
            throws Exception {

        String body = MAPPER.writeValueAsString(
                Map.of(
                        "lat", location.latitude(),
                        "lng", location.longitude()
                )
        );

        expectJson(
                post(
                        "/api/riders/"
                                + rider.id()
                                + "/location",
                        body,
                        rider.token()
                ),
                200
        );
    }

    // ==========================================
    // GET RIDER OFFERS
    // ==========================================

    JsonNode getOffers(Actor rider)
            throws Exception {

        return expectJson(
                get(
                        "/api/riders/"
                                + rider.id()
                                + "/offers",
                        rider.token()
                ),
                200
        ).path("offers");
    }

    // ==========================================
    // ACCEPT RIDER OFFER
    // ==========================================

    HttpResponse<String> acceptOffer(
            Actor rider,
            String offerId
    ) throws Exception {

        return post(
                "/api/riders/"
                        + rider.id()
                        + "/offers/"
                        + offerId
                        + "/accept",
                "",
                rider.token()
        );
    }

    // ==========================================
    // PAYMENT WEBHOOK PAYLOAD
    // ==========================================

    String paymentPayload(
            UUID orderId,
            String eventId
    ) throws Exception {

        return MAPPER.writeValueAsString(
                Map.of(
                        "id", eventId,
                        "type", "payment.succeeded",
                        "data", Map.of(
                                "order_id",
                                orderId.toString(),
                                "amount", 250.00
                        )
                )
        );
    }

    // ==========================================
    // SIGNED PAYMENT WEBHOOK
    // ==========================================

    HttpResponse<String> sendSignedPayment(
            String body
    ) throws Exception {

        long timestamp =
                Instant.now().getEpochSecond();

        Mac mac = Mac.getInstance("HmacSHA256");

        mac.init(
                new SecretKeySpec(
                        WEBHOOK_SECRET.getBytes(
                                StandardCharsets.UTF_8
                        ),
                        "HmacSHA256"
                )
        );

        byte[] signatureBytes = mac.doFinal(
                (timestamp + "." + body).getBytes(
                        StandardCharsets.UTF_8
                )
        );

        String signature = "t=" + timestamp
                + ",v1="
                + HexFormat.of().formatHex(
                        signatureBytes
                );

        return send(
                "POST",
                "/api/payments/webhook",
                body,
                null,
                Map.of(
                        "X-Signature",
                        signature
                )
        );
    }

    // ==========================================
    // HTTP GET
    // ==========================================

    HttpResponse<String> get(
            String path,
            String token
    ) throws Exception {

        return send(
                "GET",
                path,
                null,
                token,
                Map.of()
        );
    }

    // ==========================================
    // HTTP POST
    // ==========================================

    HttpResponse<String> post(
            String path,
            String body,
            String token
    ) throws Exception {

        return send(
                "POST",
                path,
                body,
                token,
                Map.of()
        );
    }

    // ==========================================
    // COMMON HTTP REQUEST EXECUTION
    // ==========================================

    private HttpResponse<String> send(
            String method,
            String path,
            String body,
            String token,
            Map<String, String> headers
    ) throws Exception {

        if (!path.startsWith("/api/")
                || path.contains("..")
                || path.contains("#")) {

            throw new IllegalArgumentException(
                    "Invalid API path"
            );
        }

        HttpRequest.Builder builder =
                HttpRequest.newBuilder(
                        baseUri.resolve(path)
                )
                .timeout(Duration.ofSeconds(15))
                .header(
                        "Accept",
                        "application/json"
                );

        if (token != null && !token.isBlank()) {

            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        headers.forEach(builder::header);

        if ("POST".equals(method)) {

            builder.header(
                    "Content-Type",
                    "application/json"
            );

            builder.POST(
                    HttpRequest.BodyPublishers.ofString(
                            body == null ? "" : body
                    )
            );

        } else {

            builder.GET();
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    // ==========================================
    // JSON RESPONSE VALIDATION
    // ==========================================

    JsonNode expectJson(
            HttpResponse<String> response,
            int expectedStatus
    ) throws Exception {

        assertEquals(
                expectedStatus,
                response.statusCode(),
                "Unexpected HTTP response status"
        );

        return MAPPER.readTree(response.body());
    }

    // ==========================================
    // TEST LOCATION RECORD
    // ==========================================

    private record TestLocation(

            double latitude,

            double longitude

    ) {
    }

    // ==========================================
    // EVALUATION ACTOR RECORD
    // ==========================================

    record Actor(

            UUID id,

            String token

    ) {

        @Override
        public String toString() {

            return "Actor[id=" + id
                    + ", token=REDACTED]";
        }
    }
}