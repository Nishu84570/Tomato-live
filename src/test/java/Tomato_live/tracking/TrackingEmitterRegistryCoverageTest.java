package Tomato_live.tracking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.UUID;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrackingEmitterRegistryCoverageTest {

    private TrackingEmitterRegistry registry;

    @BeforeEach
    void setUp() {

        registry = new TrackingEmitterRegistry();
    }

    @Test
    void shouldRegisterNewSubscription() {

        var subscription = subscription(UUID.randomUUID());

        registry.register(subscription);

        assertEquals(
                1,
                registry.activeConnections()
        );

        assertTrue(
                registry.findAll().contains(subscription)
        );

        assertFalse(subscription.isClosed());
    }

    @Test
    void shouldNotDuplicateSameSubscription() {

        var subscription = subscription(UUID.randomUUID());

        registry.register(subscription);

        registry.register(subscription);

        assertEquals(
                1,
                registry.activeConnections()
        );
    }

    @Test
    void shouldAllowMultipleConnectionsForSameOrder() {

        UUID orderId = UUID.randomUUID();

        var first = subscription(orderId);

        var second = subscription(orderId);

        registry.register(first);

        registry.register(second);

        assertNotEquals(

                first.getSubscriptionId(),

                second.getSubscriptionId()
        );

        assertEquals(

                2,

                registry.findByOrderId(orderId).size()
        );
    }

    @Test
    void shouldFilterSubscriptionsByOrder() {

        UUID firstOrder = UUID.randomUUID();

        UUID secondOrder = UUID.randomUUID();

        var first = subscription(firstOrder);

        var second = subscription(secondOrder);

        registry.register(first);

        registry.register(second);

        assertEquals(

                1,

                registry.findByOrderId(firstOrder).size()
        );

        assertTrue(

                registry.findByOrderId(firstOrder)
                        .contains(first)
        );

        assertFalse(

                registry.findByOrderId(firstOrder)
                        .contains(second)
        );
    }

    @Test
    void shouldFilterSubscriptionsByAssignedRider() {

        UUID riderId = UUID.randomUUID();

        var first = subscription(UUID.randomUUID());

        var second = subscription(UUID.randomUUID());

        var unassigned = subscription(UUID.randomUUID());

        first.setRiderId(riderId);

        second.setRiderId(UUID.randomUUID());

        registry.register(first);

        registry.register(second);

        registry.register(unassigned);

        var matches = registry.findByRiderId(riderId);

        assertEquals(1, matches.size());

        assertTrue(matches.contains(first));

        assertFalse(matches.contains(second));

        assertFalse(matches.contains(unassigned));
    }

    @Test
    void shouldRemoveAndCloseSubscription() {

        var subscription = subscription(UUID.randomUUID());

        registry.register(subscription);

        registry.remove(subscription);

        assertEquals(
                0,
                registry.activeConnections()
        );

        assertTrue(subscription.isClosed());

        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void shouldHandleRepeatedRemovalSafely() {

        var subscription = subscription(UUID.randomUUID());

        registry.register(subscription);

        registry.remove(subscription);

        registry.remove(subscription);

        assertEquals(
                0,
                registry.activeConnections()
        );

        assertTrue(subscription.isClosed());
    }

    @Test
    void shouldCloseSubscriptionOnlyOnce() {

        var subscription = subscription(UUID.randomUUID());

        assertTrue(subscription.markClosed());

        assertFalse(subscription.markClosed());

        assertTrue(subscription.isClosed());
    }

    @Test
    void shouldHandleConcurrentRegistrationAndRemoval()
            throws Exception {

        int connections = 100;

        var subscriptions = new ArrayList<TrackingSubscription>();

        for (int i = 0; i < connections; i++) {

            subscriptions.add(subscription(UUID.randomUUID()));
        }

        var executor = Executors.newFixedThreadPool(10);

        try {

            var registrationTasks = new ArrayList<Callable<Void>>();

            for (var subscription : subscriptions) {

                registrationTasks.add(() -> {

                    registry.register(subscription);

                    return null;
                });
            }

            for (var future : executor.invokeAll(

                    registrationTasks,

                    10,

                    TimeUnit.SECONDS
            )) {

                future.get();
            }

            assertEquals(
                    connections,
                    registry.activeConnections()
            );

            var removalTasks = new ArrayList<Callable<Void>>();

            for (var subscription : subscriptions) {

                removalTasks.add(() -> {

                    registry.remove(subscription);

                    return null;
                });
            }

            for (var future : executor.invokeAll(

                    removalTasks,

                    10,

                    TimeUnit.SECONDS
            )) {

                future.get();
            }

            assertEquals(
                    0,
                    registry.activeConnections()
            );

            assertTrue(

                    subscriptions.stream()

                            .allMatch(TrackingSubscription::isClosed)
            );

        } finally {

            executor.shutdownNow();

            executor.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            );
        }
    }

    private TrackingSubscription subscription(UUID orderId) {

        return new TrackingSubscription(

                orderId,

                mock(Jwt.class),

                mock(SseEmitter.class)
        );
    }
}