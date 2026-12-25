package Tomato_live.tracking;

import Tomato_live.order.Order;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;
import Tomato_live.restaurant.RestaurantProfile;
import Tomato_live.restaurant.RestaurantProfileRepository;
import Tomato_live.rider.RiderLocationService.RiderLocation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EtaServiceCoverageTest {

    private static final Instant NOW =
            Instant.parse("2026-12-22T10:00:00Z");

    private static final UUID RIDER_ID =
            UUID.randomUUID();

    private RestaurantProfileRepository repository;

    private EtaService service;

    private Order order;

    @BeforeEach
    void setUp() {

        repository = mock(RestaurantProfileRepository.class);

        service = new EtaService(repository);

        order = mock(Order.class);
    }

    @Test
    void shouldReturnUnknownEtaForUnpaidOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PLACED);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.PENDING);

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertUnknown(estimate, "PAYMENT_PENDING");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldUseDefaultPreparationTimeForPaidOrder() {

        UUID restaurantId = UUID.randomUUID();

        when(order.getStatus())
                .thenReturn(OrderStatus.PLACED);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.SUCCEEDED);

        when(order.getRestaurantId())
                .thenReturn(restaurantId);

        when(repository.findById(restaurantId))
                .thenReturn(Optional.empty());

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                900L,
                estimate.seconds().longValue()
        );

        assertEquals(
                15,
                estimate.minutes().intValue()
        );

        assertEquals(
                NOW.plusSeconds(900),
                estimate.estimatedDeliveryAt()
        );

        assertEquals(
                "ESTIMATED_PREPARATION",
                estimate.source()
        );
    }

    @Test
    void shouldUseRestaurantSpecificPreparationTime() {

        UUID restaurantId = UUID.randomUUID();

        RestaurantProfile restaurant =
                mock(RestaurantProfile.class);

        when(restaurant.getDefaultPrepSeconds())
                .thenReturn(300);

        when(order.getRestaurantId())
                .thenReturn(restaurantId);

        when(order.getStatus())
                .thenReturn(OrderStatus.PLACED);

        when(order.getPaymentStatus())
                .thenReturn(PaymentStatus.SUCCEEDED);

        when(repository.findById(restaurantId))
                .thenReturn(Optional.of(restaurant));

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                600L,
                estimate.seconds().longValue()
        );

        assertEquals(
                10,
                estimate.minutes().intValue()
        );
    }

    @Test
    void shouldCalculateRemainingPreparationDuration() {

        when(order.getStatus())
                .thenReturn(OrderStatus.ACCEPTED);

        when(order.getPreparationDueAt())
                .thenReturn(NOW.plusSeconds(120));

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                420L,
                estimate.seconds().longValue()
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldKeepPositivePreparationBufferWhenOverdue() {

        when(order.getStatus())
                .thenReturn(OrderStatus.ACCEPTED);

        when(order.getPreparationDueAt())
                .thenReturn(NOW.minusSeconds(300));

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                360L,
                estimate.seconds().longValue()
        );

        assertTrue(estimate.estimatedDeliveryAt().isAfter(NOW));
    }

    @Test
    void shouldFallbackWhenPreparationDeadlineIsMissing() {

        UUID restaurantId = UUID.randomUUID();

        when(order.getStatus())
                .thenReturn(OrderStatus.ACCEPTED);

        when(order.getRestaurantId())
                .thenReturn(restaurantId);

        when(repository.findById(restaurantId))
                .thenReturn(Optional.empty());

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                900L,
                estimate.seconds().longValue()
        );
    }

    @Test
    void shouldIncludeDispatchBufferForUnassignedReadyOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                "WAITING_FOR_RIDER",
                estimate.source()
        );

        assertEquals(
                300L,
                estimate.seconds().longValue()
        );

        assertEquals(
                5,
                estimate.minutes().intValue()
        );
    }

    @Test
    void shouldReturnUnknownWhenAssignedRiderLocationIsMissing() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        when(order.getRiderId())
                .thenReturn(RIDER_ID);

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertUnknown(
                estimate,
                "RIDER_LOCATION_UNAVAILABLE"
        );
    }

    @Test
    void shouldReturnUnknownWhenAssignedRiderIsOffline() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        when(order.getRiderId())
                .thenReturn(RIDER_ID);

        var estimate = service.calculate(

                order,

                Optional.of(location(28.0, 77.0, false)),

                NOW
        );

        assertUnknown(
                estimate,
                "RIDER_LOCATION_UNAVAILABLE"
        );
    }

    @Test
    void shouldCalculateLivePickupEstimate() {

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        when(order.getRiderId())
                .thenReturn(RIDER_ID);

        when(order.getPickupLat())
                .thenReturn(28.01);

        when(order.getPickupLng())
                .thenReturn(77.0);

        when(order.getDeliveryLat())
                .thenReturn(28.02);

        when(order.getDeliveryLng())
                .thenReturn(77.0);

        var estimate = service.calculate(

                order,

                Optional.of(location(28.0, 77.0, true)),

                NOW
        );

        assertEquals(
                "LIVE_PICKUP_ESTIMATE",
                estimate.source()
        );

        assertTrue(estimate.distanceKm() > 2.0);

        assertTrue(estimate.seconds() > 120);

        assertEquals(

                NOW.plusSeconds(estimate.seconds()),

                estimate.estimatedDeliveryAt()
        );
    }

    @Test
    void shouldDecreaseEtaWhenRiderMovesCloser() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        when(order.getPickupLat())
                .thenReturn(28.0);

        when(order.getPickupLng())
                .thenReturn(77.0);

        when(order.getDeliveryLat())
                .thenReturn(28.02);

        when(order.getDeliveryLng())
                .thenReturn(77.0);

        var far = service.calculate(

                order,

                Optional.of(location(28.0, 77.0, true)),

                NOW
        );

        var near = service.calculate(

                order,

                Optional.of(location(28.019, 77.0, true)),

                NOW
        );

        assertEquals(
                "LIVE_DELIVERY_ESTIMATE",
                far.source()
        );

        assertTrue(
                near.seconds() < far.seconds()
        );

        assertTrue(
                near.distanceKm() < far.distanceKm()
        );
    }

    @Test
    void shouldKeepMinimumEtaBeforeDeliveryConfirmation() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        var estimate = service.calculate(

                order,

                Optional.of(location(0.0, 0.0, true)),

                NOW
        );

        assertEquals(
                30L,
                estimate.seconds().longValue()
        );

        assertEquals(
                1,
                estimate.minutes().intValue()
        );
    }

    @Test
    void shouldNotInventEtaForOfflineDeliveryRider() {

        when(order.getStatus())
                .thenReturn(OrderStatus.PICKED_UP);

        var missing = service.calculate(
                order, Optional.empty(), NOW
        );

        var offline = service.calculate(

                order,

                Optional.of(location(28.0, 77.0, false)),

                NOW
        );

        assertUnknown(
                missing,
                "RIDER_LOCATION_UNAVAILABLE"
        );

        assertUnknown(
                offline,
                "RIDER_LOCATION_UNAVAILABLE"
        );
    }

    @Test
    void shouldReturnZeroEtaForDeliveredOrder() {

        Instant deliveredAt = NOW.minusSeconds(30);

        when(order.getStatus())
                .thenReturn(OrderStatus.DELIVERED);

        when(order.getDeliveredAt())
                .thenReturn(deliveredAt);

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertEquals(
                0L,
                estimate.seconds().longValue()
        );

        assertEquals(
                0,
                estimate.minutes().intValue()
        );

        assertEquals(
                deliveredAt,
                estimate.estimatedDeliveryAt()
        );

        assertEquals(
                "DELIVERED",
                estimate.source()
        );
    }

    @Test
    void shouldReturnUnknownEtaForCancelledOrder() {

        when(order.getStatus())
                .thenReturn(OrderStatus.CANCELLED);

        var estimate = service.calculate(
                order, Optional.empty(), NOW
        );

        assertUnknown(estimate, "CANCELLED");
    }

    private RiderLocation location(

            double lat,

            double lng,

            boolean online

    ) {

        return new RiderLocation(

                RIDER_ID,

                lat,

                lng,

                NOW.toEpochMilli(),

                online
        );
    }

    private void assertUnknown(

            EtaService.EtaEstimate estimate,

            String reason

    ) {

        assertEquals(reason, estimate.source());

        assertNull(estimate.seconds());

        assertNull(estimate.minutes());

        assertNull(estimate.distanceKm());

        assertNull(estimate.estimatedDeliveryAt());
    }
}