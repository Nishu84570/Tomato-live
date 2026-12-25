package Tomato_live.integration;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.rider.dto.LocationRequest;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RedisLocationIntegrationTest {

    private static final String GEO_KEY =
            "tomato:riders:geo";

    private static final String LAST_SEEN_KEY =
            "tomato:riders:last_seen";

    private static LettuceConnectionFactory connectionFactory;

    private static StringRedisTemplate redis;

    private RiderProfileRepository riderRepository;

    private RiderLocationService locationService;

    private final List<UUID> testRiders =
            new ArrayList<>();

    @BeforeAll
    static void initializeRedis() {

        String host = System.getenv("TEST_REDIS_HOST");

        String portValue = System.getenv("TEST_REDIS_PORT");

        if (host == null || portValue == null) {

            throw new IllegalStateException(
                    "Dedicated test Redis configuration is required"
            );
        }

        int port = Integer.parseInt(portValue);

        // Require a separate test Redis instance.

        if (port == 6379) {

            throw new IllegalStateException(
                    "Use a dedicated test Redis port, such as 6380"
            );
        }

        RedisStandaloneConfiguration configuration =
                new RedisStandaloneConfiguration(
                        host,
                        port
                );

        connectionFactory =
                new LettuceConnectionFactory(
                        configuration
                );

        connectionFactory.afterPropertiesSet();

        connectionFactory.start();

        redis = new StringRedisTemplate(
                connectionFactory
        );

        redis.afterPropertiesSet();
    }

    @BeforeEach
    void setUp() {

        riderRepository =
                mock(RiderProfileRepository.class);

        locationService =
                new RiderLocationService(
                        redis,
                        riderRepository,
                        60
                );
    }

    @AfterEach
    void removeTestRiders() {

        for (UUID rider : testRiders) {

            redis.opsForZSet().remove(
                    GEO_KEY,
                    rider.toString()
            );

            redis.opsForZSet().remove(
                    LAST_SEEN_KEY,
                    rider.toString()
            );
        }

        testRiders.clear();
    }

    @AfterAll
    static void closeRedis() {

        if (connectionFactory != null) {

            connectionFactory.destroy();
        }
    }

    @Test
    void shouldStoreRiderLocation() {

        UUID rider = registerTestRider();

        locationService.updateLocation(
                rider,
                new LocationRequest(
                        28.9845,
                        77.7064
                )
        );

        var location =
                locationService.getLocation(rider)
                        .orElseThrow();

        assertEquals(rider, location.riderId());

        assertEquals(
                28.9845,
                location.lat(),
                0.0001
        );

        assertEquals(
                77.7064,
                location.lng(),
                0.0001
        );

        assertTrue(location.online());
    }

    @Test
    void shouldUpdateExistingLocation() {

        UUID rider = registerTestRider();

        update(rider, 28.9845, 77.7064);

        update(rider, 28.9900, 77.7100);

        var location =
                locationService.getLocation(rider)
                        .orElseThrow();

        assertEquals(
                28.9900,
                location.lat(),
                0.0001
        );

        assertEquals(
                77.7100,
                location.lng(),
                0.0001
        );
    }

    @Test
    void shouldConsiderRecentlyUpdatedRiderOnline() {

        UUID rider = registerTestRider();

        update(rider, 28.9845, 77.7064);

        assertTrue(
                locationService.isOnline(rider)
        );
    }

    @Test
    void shouldConsiderStaleRiderOffline() {

        UUID rider = registerTestRider();

        update(rider, 28.9845, 77.7064);

        makeOffline(rider);

        assertFalse(
                locationService.isOnline(rider)
        );
    }

    @Test
    void shouldRestoreOnlineStatusAfterNewPing() {

        UUID rider = registerTestRider();

        update(rider, 28.9845, 77.7064);

        makeOffline(rider);

        assertFalse(
                locationService.isOnline(rider)
        );

        update(rider, 28.9850, 77.7070);

        assertTrue(
                locationService.isOnline(rider)
        );
    }

    @Test
    void shouldReturnEmptyLocationForUnknownRider() {

        UUID unknownRider = UUID.randomUUID();

        assertTrue(
                locationService.getLocation(
                        unknownRider
                ).isEmpty()
        );

        assertFalse(
                locationService.isOnline(
                        unknownRider
                )
        );
    }

    @Test
    void shouldReturnNearestRiderFirst() {

        UUID nearest = registerTestRider();

        UUID farther = registerTestRider();

        update(nearest, 28.9846, 77.7065);

        update(farther, 28.9950, 77.7150);

        List<UUID> result =
                locationService.findNearestOnlineRiders(
                        28.9845,
                        77.7064,
                        5.0
                );

        List<UUID> ownRiders = result.stream()
                .filter(id ->
                        id.equals(nearest)
                                || id.equals(farther)
                )
                .toList();

        assertEquals(
                List.of(nearest, farther),
                ownRiders
        );
    }

    @Test
    void shouldExcludeRiderOutsideSearchRadius() {

        UUID nearby = registerTestRider();

        UUID distant = registerTestRider();

        update(nearby, 28.9846, 77.7065);

        update(distant, 29.5000, 78.0000);

        List<UUID> result =
                locationService.findNearestOnlineRiders(
                        28.9845,
                        77.7064,
                        5.0
                );

        assertTrue(result.contains(nearby));

        assertFalse(result.contains(distant));
    }

    @Test
    void shouldExcludeOfflineRiderFromNearbySearch() {

        UUID online = registerTestRider();

        UUID offline = registerTestRider();

        update(online, 28.9850, 77.7070);

        update(offline, 28.9846, 77.7065);

        makeOffline(offline);

        List<UUID> result =
                locationService.findNearestOnlineRiders(
                        28.9845,
                        77.7064,
                        5.0
                );

        assertTrue(result.contains(online));

        assertFalse(result.contains(offline));
    }

    @Test
    void shouldRejectInvalidLatitude() {

        UUID rider = registerTestRider();

        assertThrows(
                ResponseStatusException.class,
                () -> update(
                        rider,
                        100.0,
                        77.7064
                )
        );
    }

    @Test
    void shouldRejectInvalidLongitude() {

        UUID rider = registerTestRider();

        assertThrows(
                ResponseStatusException.class,
                () -> update(
                        rider,
                        28.9845,
                        200.0
                )
        );
    }

    @Test
    void shouldRejectInvalidSearchRadius() {

        assertThrows(
                ResponseStatusException.class,
                () -> locationService.findNearestOnlineRiders(
                        28.9845,
                        77.7064,
                        -5.0
                )
        );
    }

    private UUID registerTestRider() {

        UUID riderId = UUID.randomUUID();

        testRiders.add(riderId);

        when(riderRepository.existsById(riderId))
                .thenReturn(true);

        return riderId;
    }

    private void update(
            UUID rider,
            double lat,
            double lng
    ) {

        locationService.updateLocation(
                rider,
                new LocationRequest(lat, lng)
        );
    }

    private void makeOffline(UUID rider) {

        long oldTimestamp =
                Instant.now()
                        .minusSeconds(65)
                        .toEpochMilli();

        redis.opsForZSet().add(
                LAST_SEEN_KEY,
                rider.toString(),
                oldTimestamp
        );
    }
}