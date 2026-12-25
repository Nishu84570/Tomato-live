package Tomato_live.integration;

import Tomato_live.load.DispatchStressApiClient;
import Tomato_live.load.DispatchStressProperties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.sql.DriverManager;

import java.time.Duration;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "DISPATCH_RESILIENCE_ENABLED",
        matches = "true"
)
@Timeout(240)
class OfferExpirationIntegrationTest {

    @Test
    void shouldExpireOfferAndReleaseReservedCapacity()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(2)) {

            UUID orderId = fixture.createReadyOrder();

            var first = fixture.awaitOffer(orderId, null, 25);

            assertEquals(
                    1,
                    fixture.occupiedSlots(first.rider().id())
            );

            assertEquals(
                    30,
                    fixture.number("""
                            SELECT EXTRACT(
                                EPOCH FROM expires_at - created_at
                            )
                            FROM rider_offers
                            WHERE id = ?
                            """, first.offer().offerId())
            );

            assertEquals(
                    0,
                    fixture.assignedOrderCount(orderId)
            );

            System.out.println(
                    "Waiting for actual offer expiration..."
            );

            fixture.awaitExpired(first);

            assertEquals(
                    "EXPIRED",
                    fixture.offerStatus(first.offer().offerId())
            );

            assertEquals(
                    0,
                    fixture.occupiedSlots(first.rider().id())
            );

            var second = fixture.awaitOffer(
                    orderId,
                    first.rider().id(),
                    25
            );

            assertNotEquals(
                    first.rider().id(),
                    second.rider().id()
            );

            fixture.acceptAndDeliver(second);

            fixture.assertDelivered(
                    orderId,
                    second.rider().id()
            );

            fixture.assertAllSlotsReleased();

            System.out.println(
                    "[PASS] Offer expired and reserved capacity released"
            );
        }
    }
}


// ========================================================
// Shared fixture for Batch 44 resilience integration tests
// ========================================================

final class DispatchResilienceFixture
        implements AutoCloseable {

    private static final URI BASE_URI =
            URI.create("http://127.0.0.1:8081");

    private static final String DATABASE_URL =
            "jdbc:postgresql://127.0.0.1:5434/tomato_test";

    private final DispatchStressApiClient api;

    private final DispatchStressApiClient.Actors actors;

    private final HttpClient httpClient;

    private final UUID runId = UUID.randomUUID();

    private long lastHeartbeat;

    private boolean heartbeatEnabled = true;

    DispatchResilienceFixture(int riderCount)
            throws Exception {

        double[] coordinates = findIsolatedLocation();

        String secret =
                System.getenv("PAYMENT_WEBHOOK_SECRET");

        if (secret == null || secret.isBlank()) {

            throw new IllegalStateException(
                    "PAYMENT_WEBHOOK_SECRET is required"
            );
        }

        DispatchStressProperties properties =
                new DispatchStressProperties(

                        true,

                        BASE_URI,

                        2,

                        riderCount,

                        1,

                        1,

                        1,

                        1,

                        5,

                        180,

                        15,

                        coordinates[0],

                        coordinates[1],

                        secret,

                        runId.toString()
                );

        api = new DispatchStressApiClient(properties);

        httpClient = HttpClient.newBuilder()

                .connectTimeout(Duration.ofSeconds(5))

                .followRedirects(HttpClient.Redirect.NEVER)

                .build();

        actors = api.createActors();

        assertEquals(
                riderCount,
                actors.riders().size()
        );

        assertEquals(
                1,
                actors.customers().size()
        );

        assertEquals(
                1,
                actors.restaurants().size()
        );

        heartbeatAll();

        System.out.println(
                "[FIXTURE] Run ID: " + runId
        );

        System.out.println(

                "[FIXTURE] Isolated coordinates: "

                        + coordinates[0]

                        + ", "

                        + coordinates[1]
        );
    }

    List<DispatchStressApiClient.Actor> riders() {

        return actors.riders();
    }

    UUID createReadyOrder()
            throws Exception {

        heartbeatIfDue();

        var customer = actors.customers().getFirst();

        var restaurant = actors.restaurants().getFirst();

        UUID orderId = api.createOrder(
                customer,
                restaurant
        );

        api.pay(orderId);

        var paidOrder = api.getOrder(
                orderId,
                customer
        );

        assertEquals(

                "SUCCEEDED",

                paidOrder.path("payment_status").asText()
        );

        api.updateStatus(
                orderId,
                "ACCEPTED",
                restaurant
        );

        api.updateStatus(
                orderId,
                "READY",
                restaurant
        );

        return orderId;
    }

    void heartbeatAll() throws Exception {

        for (var rider : actors.riders()) {

            api.pingRider(rider);
        }

        lastHeartbeat = System.nanoTime();
    }

    void heartbeatIfDue() throws Exception {

        if (heartbeatEnabled

                && System.nanoTime() - lastHeartbeat
                >= TimeUnit.SECONDS.toNanos(5)) {

            heartbeatAll();
        }
    }

    void disableHeartbeat() {

        heartbeatEnabled = false;
    }

    void enableHeartbeat() throws Exception {

        heartbeatEnabled = true;

        heartbeatAll();
    }

    LocatedOffer awaitOffer(

            UUID orderId,

            UUID excludedRider,

            int timeoutSeconds

    ) throws Exception {

        return awaitAnyOffer(

                Set.of(orderId),

                excludedRider,

                timeoutSeconds
        );
    }

    LocatedOffer awaitAnyOffer(

            Set<UUID> orderIds,

            UUID excludedRider,

            int timeoutSeconds

    ) throws Exception {

        long deadline = System.nanoTime()

                + TimeUnit.SECONDS.toNanos(timeoutSeconds);

        while (System.nanoTime() < deadline) {

            heartbeatIfDue();

            for (var rider : actors.riders()) {

                if (rider.id().equals(excludedRider)) {

                    continue;
                }

                for (var offer : api.getOffers(rider)) {

                    if (orderIds.contains(offer.orderId())) {

                        return new LocatedOffer(
                                rider,
                                offer
                        );
                    }
                }
            }

            Thread.sleep(300);
        }

        throw new AssertionError(

                "No eligible offer received for "

                        + orderIds
        );
    }

    boolean accept(LocatedOffer located)
            throws Exception {

        return api.acceptOffer(

                located.rider(),

                located.offer()
        );
    }

    void reject(LocatedOffer located)
            throws Exception {

        String path = "/api/riders/"

                + located.rider().id()

                + "/offers/"

                + located.offer().offerId()

                + "/reject";

        HttpRequest request = HttpRequest.newBuilder(

                        BASE_URI.resolve(path)
                )

                .timeout(Duration.ofSeconds(15))

                .header(

                        "Authorization",

                        "Bearer " + located.rider().token()
                )

                .POST(HttpRequest.BodyPublishers.noBody())

                .build();

        var response = httpClient.send(

                request,

                HttpResponse.BodyHandlers.discarding()
        );

        assertEquals(
                204,
                response.statusCode()
        );
    }

    void deliver(LocatedOffer located)
            throws Exception {

        heartbeatIfDue();

        api.updateStatus(

                located.offer().orderId(),

                "PICKED_UP",

                located.rider()
        );

        api.updateStatus(

                located.offer().orderId(),

                "DELIVERED",

                located.rider()
        );
    }

    void acceptAndDeliver(LocatedOffer located)
            throws Exception {

        assertTrue(

                accept(located),

                "Offer acceptance failed"
        );

        deliver(located);
    }

    void awaitExpired(LocatedOffer located)
            throws Exception {

        awaitCondition(

                () -> "EXPIRED".equals(

                        offerStatus(
                                located.offer().offerId()
                        )
                ),

                50,

                "Offer did not expire"
        );
    }

    void awaitDispatchAttempt(UUID orderId)
            throws Exception {

        awaitCondition(

                () -> number("""
                        SELECT COUNT(*)
                        FROM dispatch_jobs
                        WHERE order_id = ?
                          AND attempt_count > 0
                        """, orderId) == 1,

                25,

                "Dispatch worker did not process order"
        );
    }

    void awaitCondition(

            CheckedCondition condition,

            int timeoutSeconds,

            String failureMessage

    ) throws Exception {

        long deadline = System.nanoTime()

                + TimeUnit.SECONDS.toNanos(timeoutSeconds);

        while (System.nanoTime() < deadline) {

            heartbeatIfDue();

            if (condition.evaluate()) {

                return;
            }

            Thread.sleep(300);
        }

        fail(failureMessage);
    }

    void waitAndCheck(

            int seconds,

            CheckedAction action

    ) throws Exception {

        long deadline = System.nanoTime()

                + TimeUnit.SECONDS.toNanos(seconds);

        do {

            heartbeatIfDue();

            action.execute();

            long remaining =
                    deadline - System.nanoTime();

            if (remaining <= 0) {

                break;
            }

            Thread.sleep(

                    Math.min(

                            300,

                            Math.max(

                                    1,

                                    TimeUnit.NANOSECONDS
                                            .toMillis(remaining)
                            )
                    )
            );

        } while (true);
    }

    void assertNoAssignment(UUID orderId)
            throws Exception {

        assertEquals(

                0,

                assignedOrderCount(orderId),

                "Order unexpectedly assigned"
        );
    }

    void assertNoOffer(UUID orderId)
            throws Exception {

        assertEquals(

                0,

                number("""
                        SELECT COUNT(*)
                        FROM rider_offers
                        WHERE order_id = ?
                        """, orderId),

                "Order unexpectedly received an offer"
        );
    }

    long assignedOrderCount(UUID orderId)
            throws Exception {

        return number("""
                SELECT COUNT(*)
                FROM orders
                WHERE id = ?
                  AND rider_id IS NOT NULL
                """, orderId);
    }

    long occupiedSlots(UUID riderId)
            throws Exception {

        return number("""
                SELECT occupied_slots
                FROM rider_profiles
                WHERE user_id = ?
                """, riderId);
    }

    String offerStatus(UUID offerId)
            throws Exception {

        return String.valueOf(

                scalar("""
                        SELECT status
                        FROM rider_offers
                        WHERE id = ?
                        """, offerId)
        );
    }

    void assertAcceptedExactlyOnce(

            UUID orderId,

            UUID riderId

    ) throws Exception {

        assertEquals(

                1,

                number("""
                        SELECT COUNT(*)
                        FROM rider_offers
                        WHERE order_id = ?
                          AND status = 'ACCEPTED'
                        """, orderId),

                "Exactly one accepted offer required"
        );

        assertEquals(

                1,

                number("""
                        SELECT COUNT(*)
                        FROM orders
                        WHERE id = ?
                          AND rider_id = ?
                        """, orderId, riderId)
        );

        assertEquals(

                1,

                number("""
                        SELECT COUNT(*)
                        FROM rider_offers
                        WHERE order_id = ?
                          AND rider_id = ?
                          AND status = 'ACCEPTED'
                          AND responded_at < expires_at
                        """, orderId, riderId)
        );

        assertEquals(

                1,

                number("""
                        SELECT COUNT(*)
                        FROM dispatch_jobs
                        WHERE order_id = ?
                          AND completed_at IS NOT NULL
                        """, orderId)
        );
    }

    void assertDelivered(

            UUID orderId,

            UUID riderId

    ) throws Exception {

        assertAcceptedExactlyOnce(
                orderId,
                riderId
        );

        assertEquals(

                1,

                number("""
                        SELECT COUNT(*)
                        FROM orders
                        WHERE id = ?
                          AND rider_id = ?
                          AND status = 'DELIVERED'
                          AND payment_status = 'SUCCEEDED'
                          AND paid_at <= accepted_at
                          AND accepted_at <= ready_at
                          AND ready_at <= assigned_at
                          AND assigned_at <= picked_up_at
                          AND picked_up_at <= delivered_at
                        """, orderId, riderId)
        );

        assertEquals(

                0,

                number("""
                        SELECT COUNT(*)
                        FROM rider_offers
                        WHERE order_id = ?
                          AND status = 'PENDING'
                        """, orderId)
        );
    }

    void assertAllSlotsReleased()
            throws Exception {

        for (var rider : actors.riders()) {

            assertEquals(

                    0,

                    occupiedSlots(rider.id()),

                    "Rider capacity was not released"
            );
        }
    }

    List<Boolean> raceAcceptances(

            LocatedOffer first,

            LocatedOffer second

    ) throws Exception {

        var executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready =
                new CountDownLatch(2);

        CountDownLatch start =
                new CountDownLatch(1);

        try {

            Callable<Boolean> firstTask = () -> {

                ready.countDown();

                start.await();

                return accept(first);
            };

            Callable<Boolean> secondTask = () -> {

                ready.countDown();

                start.await();

                return accept(second);
            };

            var firstFuture =
                    executor.submit(firstTask);

            var secondFuture =
                    executor.submit(secondTask);

            assertTrue(

                    ready.await(5, TimeUnit.SECONDS),

                    "Acceptance workers failed to initialize"
            );

            start.countDown();

            return List.of(

                    firstFuture.get(
                            20,
                            TimeUnit.SECONDS
                    ),

                    secondFuture.get(
                            20,
                            TimeUnit.SECONDS
                    )
            );

        } finally {

            start.countDown();

            executor.shutdownNow();

            assertTrue(

                    executor.awaitTermination(
                            20,
                            TimeUnit.SECONDS
                    )
            );
        }
    }

    long number(

            String sql,

            Object... parameters

    ) throws Exception {

        Object result = scalar(
                sql,
                parameters
        );

        if (!(result instanceof Number number)) {

            throw new IllegalStateException(

                    "Expected numeric database result"
            );
        }

        return number.longValue();
    }

    private static Object scalar(

            String sql,

            Object... parameters

    ) throws Exception {

        String username =
                System.getenv("TEST_DB_USERNAME");

        String password =
                System.getenv("TEST_DB_PASSWORD");

        if (username == null || password == null) {

            throw new IllegalStateException(

                    "Test database credentials are required"
            );
        }

        try (

                var connection = DriverManager.getConnection(

                        DATABASE_URL,

                        username,

                        password
                );

                var statement =
                        connection.prepareStatement(sql)

        ) {

            connection.setReadOnly(true);

            statement.setQueryTimeout(10);

            for (int i = 0; i < parameters.length; i++) {

                statement.setObject(
                        i + 1,
                        parameters[i]
                );
            }

            try (var result = statement.executeQuery()) {

                if (!result.next()) {

                    throw new IllegalStateException(

                            "Database query returned no rows"
                    );
                }

                return result.getObject(1);
            }
        }
    }

    private double[] findIsolatedLocation()
            throws Exception {

        assertEquals(

                "tomato_test",

                scalar("SELECT current_database()")
        );

        ThreadLocalRandom random =
                ThreadLocalRandom.current();

        for (int attempt = 0; attempt < 100; attempt++) {

            double lat =
                    10 + random.nextInt(40) * 0.5;

            double lng =
                    66 + random.nextInt(55) * 0.5;

            Number restaurants = (Number) scalar("""
                    SELECT COUNT(*)
                    FROM restaurant_profiles
                    WHERE ABS(lat - ?) <= 0.30
                      AND ABS(lng - ?) <= 0.40
                    """, lat, lng);

            if (restaurants.longValue() != 0) {

                continue;
            }

            if (hasNearbyRedisRiders(lat, lng)) {

                continue;
            }

            return new double[]{lat, lng};
        }

        throw new IllegalStateException(

                "Could not find isolated test coordinates"
        );
    }

    private boolean hasNearbyRedisRiders(

            double lat,

            double lng

    ) throws Exception {

        Process process = new ProcessBuilder(

                "docker",

                "compose",

                "-f",

                "docker-compose.test.yml",

                "exec",

                "-T",

                "redis-test",

                "redis-cli",

                "--raw",

                "GEOSEARCH",

                "tomato:riders:geo",

                "FROMLONLAT",

                Double.toString(lng),

                Double.toString(lat),

                "BYRADIUS",

                "20",

                "km",

                "COUNT",

                "1"

        ).redirectErrorStream(true).start();

        if (!process.waitFor(15, TimeUnit.SECONDS)) {

            process.destroyForcibly();

            throw new IllegalStateException(

                    "Redis isolation check timed out"
            );
        }

        String output = new String(

                process.getInputStream().readAllBytes(),

                java.nio.charset.StandardCharsets.UTF_8

        ).trim();

        if (process.exitValue() != 0
                || output.startsWith("ERR")
                || output.startsWith("NOAUTH")) {

            throw new IllegalStateException(

                    "Redis isolation check failed: "

                            + output
            );
        }

        return !output.isBlank();
    }

    @Override
    public void close() {

        // Stop simulated heartbeats.
        // Retain test records for debugging and auditing.

        heartbeatEnabled = false;
    }

    record LocatedOffer(

            DispatchStressApiClient.Actor rider,

            DispatchStressApiClient.Offer offer

    ) {
    }

    @FunctionalInterface
    interface CheckedCondition {

        boolean evaluate() throws Exception;
    }

    @FunctionalInterface
    interface CheckedAction {

        void execute() throws Exception;
    }
}