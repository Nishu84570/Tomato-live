package Tomato_live.tracking;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.tracking.dto.TrackingResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrackingBroadcastServiceCoverageTest {

    private final UUID orderId = UUID.randomUUID();

    private final UUID riderId = UUID.randomUUID();

    private TrackingService trackingService;

    private TrackingEmitterRegistry registry;

    private TrackingBroadcastService service;

    private JsonMapper mapper;

    private Jwt jwt;

    @BeforeEach
    void setUp() {

        trackingService = mock(TrackingService.class);

        registry = new TrackingEmitterRegistry();

        mapper = JsonMapper.builder().build();

        service = new TrackingBroadcastService(

                trackingService,

                registry,

                mapper
        );

        jwt = mock(Jwt.class);

        when(jwt.getExpiresAt())
                .thenReturn(Instant.now().plusSeconds(3600));
    }

    @Test
    void shouldRegisterAuthorizedSseSubscription() {

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(response(
                        orderId,
                        OrderStatus.PICKED_UP,
                        riderId
                ));

        SseEmitter emitter = service.subscribe(orderId, jwt);

        assertNotNull(emitter);

        assertEquals(
                1,
                registry.activeConnections()
        );

        var registered = registry.findAll().getFirst();

        assertEquals(orderId, registered.getOrderId());

        assertEquals(riderId, registered.getRiderId());

        assertSame(emitter, registered.getEmitter());

        registry.remove(registered);

        emitter.complete();
    }

    @Test
    void shouldRejectUnauthorizedSseSubscription() {

        when(trackingService.getTracking(orderId, jwt))

                .thenThrow(new ResponseStatusException(
                        HttpStatus.FORBIDDEN
                ));

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> service.subscribe(orderId, jwt)
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        assertEquals(
                0,
                registry.activeConnections()
        );
    }

    @Test
    void shouldSendActualTrackingResponseDuringRefresh()
            throws Exception {

        var subscription = register(orderId, riderId, jwt);

        var tracking = response(

                orderId,

                OrderStatus.PICKED_UP,

                riderId
        );

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(tracking);

        service.refreshActiveSubscriptions();

        var captor = ArgumentCaptor.forClass(
                SseEmitter.SseEventBuilder.class
        );

        verify(subscription.getEmitter())
                .send(captor.capture());

        assertTrue(

                captor.getValue().build().stream()

                        .anyMatch(data ->
                                tracking.equals(data.getData()))
        );

        assertFalse(subscription.isClosed());
    }

    @Test
    void shouldCloseSubscriptionWhenTokenExpires() {

        Jwt expiredToken = mock(Jwt.class);

        when(expiredToken.getExpiresAt())

                .thenReturn(Instant.now().minusSeconds(60));

        var subscription = register(
                orderId,
                riderId,
                expiredToken
        );

        service.refreshActiveSubscriptions();

        assertTrue(subscription.isClosed());

        assertEquals(
                0,
                registry.activeConnections()
        );

        verify(subscription.getEmitter()).complete();

        verifyNoInteractions(trackingService);
    }

    @Test
    void shouldCloseSubscriptionWithoutTokenExpiry() {

        Jwt invalidToken = mock(Jwt.class);

        var subscription = register(
                orderId,
                riderId,
                invalidToken
        );

        service.refreshActiveSubscriptions();

        assertTrue(subscription.isClosed());

        verify(subscription.getEmitter()).complete();

        verifyNoInteractions(trackingService);
    }

    @Test
    void shouldRemoveDeliveredOrderSubscription()
            throws Exception {

        var subscription = register(orderId, riderId, jwt);

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(response(
                        orderId,
                        OrderStatus.DELIVERED,
                        riderId
                ));

        service.refreshActiveSubscriptions();

        verify(subscription.getEmitter())

                .send(any(SseEmitter.SseEventBuilder.class));

        verify(subscription.getEmitter()).complete();

        assertTrue(subscription.isClosed());

        assertEquals(
                0,
                registry.activeConnections()
        );
    }

    @Test
    void shouldRemoveCancelledOrderSubscription()
            throws Exception {

        var subscription = register(orderId, riderId, jwt);

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(response(
                        orderId,
                        OrderStatus.CANCELLED,
                        riderId
                ));

        service.refreshActiveSubscriptions();

        verify(subscription.getEmitter())

                .send(any(SseEmitter.SseEventBuilder.class));

        verify(subscription.getEmitter()).complete();

        assertTrue(subscription.isClosed());
    }

    @Test
    void shouldCleanUpConnectionWhenSendingFails()
            throws Exception {

        var subscription = register(orderId, riderId, jwt);

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(response(
                        orderId,
                        OrderStatus.PICKED_UP,
                        riderId
                ));

        doThrow(new IOException("Client disconnected"))

                .when(subscription.getEmitter())

                .send(any(SseEmitter.SseEventBuilder.class));

        assertDoesNotThrow(
                service::refreshActiveSubscriptions
        );

        assertTrue(subscription.isClosed());

        assertEquals(
                0,
                registry.activeConnections()
        );

        verify(subscription.getEmitter()).complete();
    }

    @Test
    void shouldCloseSubscriptionWhenTrackingAccessIsRevoked() {

        var subscription = register(orderId, riderId, jwt);

        when(trackingService.getTracking(orderId, jwt))

                .thenThrow(new ResponseStatusException(
                        HttpStatus.FORBIDDEN
                ));

        service.refreshActiveSubscriptions();

        assertTrue(subscription.isClosed());

        assertEquals(
                0,
                registry.activeConnections()
        );
    }

    @Test
    void shouldRefreshOnlyMatchingRiderSubscriptions()
            throws Exception {

        UUID unrelatedOrder = UUID.randomUUID();

        UUID unrelatedRider = UUID.randomUUID();

        var matching = register(orderId, riderId, jwt);

        var unrelated = register(
                unrelatedOrder,
                unrelatedRider,
                jwt
        );

        when(trackingService.getTracking(orderId, jwt))

                .thenReturn(response(
                        orderId,
                        OrderStatus.PICKED_UP,
                        riderId
                ));

        byte[] event = mapper.writeValueAsBytes(

                new TrackingLocationEvent(

                        riderId,

                        28.0,

                        77.0,

                        System.currentTimeMillis()
                )
        );

        service.onLocationEvent(event);

        verify(trackingService)

                .getTracking(orderId, jwt);

        verify(trackingService, never())

                .getTracking(unrelatedOrder, jwt);

        verify(matching.getEmitter())

                .send(any(SseEmitter.SseEventBuilder.class));

        verifyNoInteractions(unrelated.getEmitter());
    }

    @Test
    void shouldIgnoreMalformedLocationEvent() {

        byte[] invalid = "invalid-json"

                .getBytes(StandardCharsets.UTF_8);

        assertDoesNotThrow(

                () -> service.onLocationEvent(invalid)
        );

        verifyNoInteractions(trackingService);
    }

    @Test
    void shouldIgnoreLocationEventWithoutRiderId()
            throws Exception {

        byte[] body = mapper.writeValueAsBytes(

                new TrackingLocationEvent(

                        null,

                        28.0,

                        77.0,

                        System.currentTimeMillis()
                )
        );

        service.onLocationEvent(body);

        verifyNoInteractions(trackingService);
    }

    @Test
    void shouldHandleAlreadyClosedEmitterDuringCleanup() {

        var subscription = register(orderId, riderId, jwt);

        when(trackingService.getTracking(orderId, jwt))

                .thenThrow(new IllegalStateException(
                        "Connection already closed"
                ));

        doThrow(new IllegalStateException(
                "Emitter already completed"
        )).when(subscription.getEmitter()).complete();

        assertDoesNotThrow(
                service::refreshActiveSubscriptions
        );

        assertTrue(subscription.isClosed());

        assertEquals(
                0,
                registry.activeConnections()
        );
    }

    private TrackingSubscription register(

            UUID order,

            UUID rider,

            Jwt token

    ) {

        var subscription = new TrackingSubscription(

                order,

                token,

                mock(SseEmitter.class)
        );

        subscription.setRiderId(rider);

        registry.register(subscription);

        return subscription;
    }

    private TrackingResponse response(

            UUID order,

            OrderStatus status,

            UUID rider

    ) {

        Instant now = Instant.now();

        return new TrackingResponse(

                order,

                status,

                PaymentStatus.SUCCEEDED,

                rider,

                null,

                new TrackingResponse.LocationPoint(28.0, 77.0),

                new TrackingResponse.LocationPoint(28.02, 77.0),

                5,

                300L,

                1.5,

                now.plusSeconds(300),

                "LIVE_DELIVERY_ESTIMATE",

                null,

                now,

                now
        );
    }
}