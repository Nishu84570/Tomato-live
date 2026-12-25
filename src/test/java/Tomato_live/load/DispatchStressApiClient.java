package Tomato_live.load;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;

import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class DispatchStressApiClient {

    private static final JsonMapper MAPPER =
            JsonMapper.builder().build();

    private final DispatchStressProperties properties;

    private final HttpClient client;

    public DispatchStressApiClient(
            DispatchStressProperties properties
    ) {

        this.properties = properties;

        this.client = HttpClient.newBuilder()

                .connectTimeout(Duration.ofSeconds(5))

                .followRedirects(HttpClient.Redirect.NEVER)

                .version(HttpClient.Version.HTTP_1_1)

                .build();
    }

    public Actors createActors() throws Exception {

        String body = MAPPER.writeValueAsString(

                Map.of(

                        "riders", properties.riders(),

                        "restaurants", properties.restaurants(),

                        "customers", properties.customers(),

                        "rider_capacity",
                        properties.riderCapacity(),

                        "near", Map.of(

                                "lat", properties.latitude(),

                                "lng", properties.longitude()
                        )
                )
        );

        HttpResponse<String> response = send(

                "POST",

                "/api/eval/actors",

                null,

                body,

                Map.of(),

                180
        );

        JsonNode json = expect(response, 200);

        List<Actor> customers =
                parseActors(json.path("customers"));

        List<Actor> restaurants =
                parseActors(json.path("restaurants"));

        List<Actor> riders =
                parseActors(json.path("riders"));

        if (customers.size() != properties.customers()
                || restaurants.size() != properties.restaurants()
                || riders.size() != properties.riders()) {

            throw new IllegalStateException(
                    "Unexpected evaluation actor count"
            );
        }

        for (JsonNode rider : json.path("riders")) {

            if (rider.path("capacity").asInt()
                    != properties.riderCapacity()) {

                throw new IllegalStateException(
                        "Unexpected rider capacity"
                );
            }
        }

        return new Actors(
                customers,
                restaurants,
                riders
        );
    }

    private List<Actor> parseActors(JsonNode array) {

        if (!array.isArray()) {

            throw new IllegalStateException(
                    "Invalid evaluation actor response"
            );
        }

        List<Actor> actors = new ArrayList<>();

        for (JsonNode node : array) {

            actors.add(

                    new Actor(

                            UUID.fromString(
                                    node.path("id").asText()
                            ),

                            node.path("token").asText()
                    )
            );
        }

        return List.copyOf(actors);
    }

    public UUID createOrder(

            Actor customer,
            Actor restaurant

    ) throws Exception {

        String body = MAPPER.writeValueAsString(

                Map.of(

                        "restaurant_id",
                        restaurant.id().toString(),

                        "total", 250,

                        "description",
                        properties.orderDescription(),

                        "delivery_lat",
                        properties.latitude() + 0.0055,

                        "delivery_lng",
                        properties.longitude() + 0.0036
                )
        );

        HttpResponse<String> response = send(

                "POST",

                "/api/orders",

                customer.token(),

                body,

                Map.of(

                        "Idempotency-Key",

                        UUID.randomUUID().toString()
                ),

                properties.requestTimeoutSeconds()
        );

        JsonNode json = expect(response, 201);

        requireStatus(json, "PLACED");

        if (!"PENDING".equals(
                json.path("payment_status").asText()
        )) {

            throw new IllegalStateException(
                    "New order payment must be PENDING"
            );
        }

        return UUID.fromString(
                json.path("id").asText()
        );
    }

    public void pay(UUID orderId) throws Exception {

        String body = MAPPER.writeValueAsString(

                Map.of(

                        "id",
                        "evt_" + UUID.randomUUID(),

                        "type",
                        "payment.succeeded",

                        "data", Map.of(

                                "order_id",
                                orderId.toString(),

                                "amount",
                                250
                        )
                )
        );

        long timestamp =
                Instant.now().getEpochSecond();

        String signedPayload =
                timestamp + "." + body;

        Mac mac = Mac.getInstance("HmacSHA256");

        mac.init(

                new SecretKeySpec(

                        properties.webhookSecret()
                                .getBytes(StandardCharsets.UTF_8),

                        "HmacSHA256"
                )
        );

        String signature = HexFormat.of().formatHex(

                mac.doFinal(

                        signedPayload.getBytes(
                                StandardCharsets.UTF_8
                        )
                )
        );

        HttpResponse<String> response = send(

                "POST",

                "/api/payments/webhook",

                null,

                body,

                Map.of(

                        "X-Signature",

                        "t=" + timestamp + ",v1=" + signature
                ),

                properties.requestTimeoutSeconds()
        );

        expectStatus(response, 200);
    }

    public JsonNode updateStatus(

            UUID orderId,
            String status,
            Actor actor

    ) throws Exception {

        String body = MAPPER.writeValueAsString(
                Map.of("status", status)
        );

        JsonNode json = expect(

                send(

                        "POST",

                        "/api/orders/" + orderId + "/status",

                        actor.token(),

                        body,

                        Map.of(),

                        properties.requestTimeoutSeconds()
                ),

                200
        );

        requireStatus(json, status);

        return json;
    }

    public JsonNode getOrder(

            UUID orderId,
            Actor actor

    ) throws Exception {

        return expect(

                send(

                        "GET",

                        "/api/orders/" + orderId,

                        actor.token(),

                        null,

                        Map.of(),

                        properties.requestTimeoutSeconds()
                ),

                200
        );
    }

    public void pingRider(
            Actor rider
    ) throws Exception {

        String body = MAPPER.writeValueAsString(

                Map.of(

                        "lat", properties.latitude(),

                        "lng", properties.longitude()
                )
        );

        expectStatus(

                send(

                        "POST",

                        "/api/riders/" + rider.id() + "/location",

                        rider.token(),

                        body,

                        Map.of(),

                        properties.requestTimeoutSeconds()
                ),

                200
        );
    }

    public List<Offer> getOffers(
            Actor rider
    ) throws Exception {

        JsonNode json = expect(

                send(

                        "GET",

                        "/api/riders/" + rider.id() + "/offers",

                        rider.token(),

                        null,

                        Map.of(),

                        properties.requestTimeoutSeconds()
                ),

                200
        );

        JsonNode offers = json.path("offers");

        if (!offers.isArray()) {

            throw new IllegalStateException(
                    "Invalid rider offers response"
            );
        }

        List<Offer> result = new ArrayList<>();

        for (JsonNode offer : offers) {

            result.add(

                    new Offer(

                            UUID.fromString(
                                    offer.path("offer_id").asText()
                            ),

                            UUID.fromString(
                                    offer.path("order_id").asText()
                            )
                    )
            );
        }

        return List.copyOf(result);
    }

    public boolean acceptOffer(

            Actor rider,
            Offer offer

    ) throws Exception {

        HttpResponse<String> response = send(

                "POST",

                "/api/riders/"

                        + rider.id()

                        + "/offers/"

                        + offer.offerId()

                        + "/accept",

                rider.token(),

                "",

                Map.of(),

                properties.requestTimeoutSeconds()
        );

        // Offer may have expired or become unavailable.
        if (response.statusCode() == 409
                || response.statusCode() == 410) {

            return false;
        }

        JsonNode json = expect(response, 200);

        if (!offer.orderId().toString().equals(
                json.path("id").asText()
        )) {

            throw new IllegalStateException(
                    "Accepted offer returned an unexpected order"
            );
        }

        if (!rider.id().toString().equals(
                json.path("rider_id").asText()
        )) {

            throw new IllegalStateException(
                    "Order assigned to unexpected rider"
            );
        }

        return true;
    }

    private HttpResponse<String> send(

            String method,
            String path,
            String token,
            String body,
            Map<String, String> headers,
            int timeoutSeconds

    ) throws Exception {

        if (!path.startsWith("/api/")
                || path.contains("..")
                || path.contains("#")) {

            throw new IllegalArgumentException(
                    "Invalid API endpoint"
            );
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(

                        properties.baseUri().resolve(path)
                )

                .timeout(Duration.ofSeconds(timeoutSeconds))

                .header("Accept", "application/json");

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

                            body == null ? "" : body,

                            StandardCharsets.UTF_8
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

    private JsonNode expect(

            HttpResponse<String> response,
            int expectedStatus

    ) throws Exception {

        expectStatus(response, expectedStatus);

        return MAPPER.readTree(response.body());
    }

    private void expectStatus(

            HttpResponse<String> response,
            int expectedStatus

    ) {

        if (response.statusCode() != expectedStatus) {

            throw new IllegalStateException(

                    "Unexpected HTTP status: "

                            + response.statusCode()

                            + ", expected: "

                            + expectedStatus

                            + ", endpoint: "

                            + response.uri().getPath()
            );
        }
    }

    private void requireStatus(

            JsonNode order,
            String expectedStatus

    ) {

        if (!expectedStatus.equals(
                order.path("status").asText()
        )) {

            throw new IllegalStateException(

                    "Unexpected order status: "

                            + order.path("status").asText()

                            + ", expected: "

                            + expectedStatus
            );
        }
    }

    public record Actor(

            UUID id,
            String token

    ) {

        public Actor {

            if (id == null
                    || token == null
                    || token.isBlank()) {

                throw new IllegalArgumentException(
                        "Invalid evaluation actor"
                );
            }
        }

        @Override
        public String toString() {

            return "Actor[id=" + id
                    + ", token=REDACTED]";
        }
    }

    public record Actors(

            List<Actor> customers,
            List<Actor> restaurants,
            List<Actor> riders

    ) {
    }

    public record Offer(

            UUID offerId,
            UUID orderId

    ) {
    }
}