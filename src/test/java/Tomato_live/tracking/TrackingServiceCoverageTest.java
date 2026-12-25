package Tomato_live.tracking;

import Tomato_live.order.Order;
import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.restaurant.RestaurantProfileRepository;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderLocationService.RiderLocation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrackingServiceCoverageTest {

    private final UUID orderId = UUID.randomUUID();

    private final UUID customerId = UUID.randomUUID();

    private final UUID riderId = UUID.randomUUID();

    private OrderRepository repository;

    private RiderLocationService locationService;

    private TrackingService service;

    private Order order;

    @BeforeEach
    void setUp() {

        repository = mock(OrderRepository.class);

        locationService = mock(RiderLocationService.class);

        var restaurantRepository =
                mock(RestaurantProfileRepository.class);

        service = new TrackingService(

                repository,

                new OrderAuthorizationService(),

                locationService,

                new EtaService(restaurantRepository)
        );

        order = mock(Order.class);

        when(order.getId())
                .thenReturn(orderId);

        when(order.getCustomerId())
                .thenReturn(customerId);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.SUCCEEDED);

        when(order.getPickupLat())
                .thenReturn(28.0);

        when(order.getPickupLng())
                .thenReturn(77.0);

        when(order.getDeliveryLat())
                .thenReturn(28.02);

        when(order.getDeliveryLng())
                .thenReturn(77.0);

        when(repository.findById(orderId))
                .thenReturn(Optional.of(order));
    }

    @Test
    void shouldReturnActualTrackingSnapshot() {

        long lastSeen = System.currentTimeMillis();

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        when(order.getRiderId())
                .thenReturn(riderId);

        when(locationService.getLocation(riderId))
                .thenReturn(Optional.of(

                        new RiderLocation(

                                riderId,

                                28.01,

                                77.0,

                                lastSeen,

                                true
                        )
                ));

        var response = service.getTracking(
                orderId,
                jwt(customerId, "CUSTOMER")
        );

        assertEquals(orderId, response.orderId());

        assertEquals(
                OrderStatus.PICKED_UP,
                response.status()
        );

        assertEquals(
                PaymentStatus.SUCCEEDED,
                response.paymentStatus()
        );

        assertEquals(riderId, response.riderId());

        assertNotNull(response.riderLocation());

        assertEquals(
                28.01,
                response.riderLocation().lat(),
                0.000001
        );

        assertEquals(
                lastSeen,
                response.riderLocation().lastSeen()
        );

        assertTrue(response.riderLocation().online());

        assertEquals(
                "LIVE_DELIVERY_ESTIMATE",
                response.etaSource()
        );

        assertNotNull(response.etaMinutes());

        assertNotNull(response.estimatedDeliveryAt());

        assertEquals(
                28.02,
                response.delivery().lat(),
                0.000001
        );
    }

    @Test
    void shouldRejectDifferentCustomerBeforeLocationLookup() {

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> service.getTracking(

                        orderId,

                        jwt(UUID.randomUUID(), "CUSTOMER")
                )
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void shouldReturnNotFoundForMissingOrder() {

        UUID missingOrder = UUID.randomUUID();

        when(repository.findById(missingOrder))
                .thenReturn(Optional.empty());

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> service.getTracking(

                        missingOrder,

                        jwt(customerId, "CUSTOMER")
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void shouldNotQueryRedisForUnassignedOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        var response = service.getTracking(

                orderId,

                jwt(customerId, "CUSTOMER")
        );

        assertNull(response.riderId());

        assertNull(response.riderLocation());

        assertEquals(
                "WAITING_FOR_RIDER",
                response.etaSource()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void shouldNotExposeRiderLocationAfterDelivery() {

        when(order.getStatus())
                .thenReturn(OrderStatus.DELIVERED);

        when(order.getRiderId())
                .thenReturn(riderId);

        when(order.getDeliveredAt())
                .thenReturn(Instant.now().minusSeconds(60));

        var response = service.getTracking(

                orderId,

                jwt(customerId, "CUSTOMER")
        );

        assertEquals(
                OrderStatus.DELIVERED,
                response.status()
        );

        assertNull(response.riderLocation());

        assertEquals(
                0,
                response.etaMinutes().intValue()
        );

        verifyNoInteractions(locationService);
    }

    @Test
    void shouldReturnUnknownEtaWhenRiderLocationMissing() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        when(order.getRiderId())
                .thenReturn(riderId);

        when(locationService.getLocation(riderId))
                .thenReturn(Optional.empty());

        var response = service.getTracking(

                orderId,

                jwt(customerId, "CUSTOMER")
        );

        assertNull(response.riderLocation());

        assertNull(response.etaMinutes());

        assertEquals(

                "RIDER_LOCATION_UNAVAILABLE",

                response.etaSource()
        );
    }

    @Test
    void shouldExposeOfflineStatusWithoutInventingEta() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        when(order.getRiderId())
                .thenReturn(riderId);

        when(locationService.getLocation(riderId))
                .thenReturn(Optional.of(

                        new RiderLocation(

                                riderId,

                                28.01,

                                77.0,

                                System.currentTimeMillis() - 70_000,

                                false
                        )
                ));

        var response = service.getTracking(

                orderId,

                jwt(customerId, "CUSTOMER")
        );

        assertNotNull(response.riderLocation());

        assertFalse(response.riderLocation().online());

        assertNull(response.etaMinutes());

        assertNull(response.estimatedDeliveryAt());
    }

    @Test
    void shouldAllowAssignedRiderToReadTracking() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        when(order.getRiderId())
                .thenReturn(riderId);

        when(locationService.getLocation(riderId))
                .thenReturn(Optional.empty());

        var response = service.getTracking(

                orderId,

                jwt(riderId, "RIDER")
        );

        assertEquals(orderId, response.orderId());

        assertEquals(riderId, response.riderId());
    }

    private Jwt jwt(UUID actorId, String role) {

        Instant now = Instant.now();

        return Jwt.withTokenValue("coverage-test-token")

                .header("alg", "HS256")

                .subject(actorId.toString())

                .claim("role", role)

                .issuedAt(now.minusSeconds(5))

                .expiresAt(now.plusSeconds(300))

                .build();
    }
}