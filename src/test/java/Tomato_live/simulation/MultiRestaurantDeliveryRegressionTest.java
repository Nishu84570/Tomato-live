package Tomato_live.simulation;

import Tomato_live.dispatch.RiderOfferService;

import Tomato_live.order.DeliveryConfirmationService;
import Tomato_live.order.OrderPickupRouteService;
import Tomato_live.order.OrderPickupRouteService.PickupStop;
import Tomato_live.order.OrderService;
import Tomato_live.order.OrderStatus;

import Tomato_live.rider.RiderLocationService;

import Tomato_live.security.JwtService;

import Tomato_live.simulation.AutonomousRiderService.DeliveryStatus;
import Tomato_live.simulation.AutonomousRiderService.DeliveryTask;
import Tomato_live.simulation.AutonomousRiderService.SimulationGateway;

import Tomato_live.simulation.SimulatedRiderRepository.SimulatedRider;
import Tomato_live.simulation.SimulatedRiderRepository.SimulationState;

import Tomato_live.simulation.SimulationPickupWaitService.PickupWait;

import Tomato_live.tracking.PickupRouteMetrics;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.*;

import static org.mockito.Mockito.*;


class MultiRestaurantDeliveryRegressionTest {

    private static final UUID ORDER_ID =
            UUID.randomUUID();

    private static final UUID RIDER_ID =
            UUID.randomUUID();

    private static final UUID RESTAURANT_ONE =
            UUID.randomUUID();

    private static final UUID RESTAURANT_TWO =
            UUID.randomUUID();

    private static final UUID RESTAURANT_THREE =
            UUID.randomUUID();


    private static final double FIRST_LAT = 28.9900;
    private static final double FIRST_LNG = 77.7100;

    private static final double SECOND_LAT = 28.9930;
    private static final double SECOND_LNG = 77.7130;

    private static final double THIRD_LAT = 28.9960;
    private static final double THIRD_LNG = 77.7160;

    private static final double DELIVERY_LAT = 29.0000;
    private static final double DELIVERY_LNG = 77.7200;


    private PickupStop stop(
            int number,
            UUID restaurantId,
            String restaurantName,
            double lat,
            double lng,
            boolean collected
    ) {

        Instant acceptedAt =
                Instant.now().minusSeconds(180);

        Instant readyAt =
                Instant.now().minusSeconds(120);

        Instant collectedAt =
                collected
                        ? Instant.now().minusSeconds(30)
                        : null;

        return new PickupStop(
                ORDER_ID,
                number,
                restaurantId,
                restaurantName,
                lat,
                lng,
                45,
                true,
                acceptedAt,
                readyAt,
                collectedAt,
                collected ? RIDER_ID : null
        );
    }


    private DeliveryTask task(
            DeliveryStatus status,
            int stopNumber,
            double pickupLat,
            double pickupLng
    ) {

        return new DeliveryTask(
                ORDER_ID,
                status,
                pickupLat,
                pickupLng,
                DELIVERY_LAT,
                DELIVERY_LNG,
                stopNumber,
                Instant.now().minusSeconds(60)
        );
    }


    // =====================================================
    // GATEWAY TESTS
    //
    // Verify actual SimulationGatewayImpl business logic
    // without requiring PostgreSQL or Redis.
    // =====================================================

    @Nested
    class GatewayTests {

        private JdbcTemplate jdbc;

        private SimulationProperties properties;

        private UserRepository userRepository;

        private OrderService orderService;

        private OrderPickupRouteService routeService;

        private DeliveryConfirmationService confirmationService;

        private JwtService jwtService;

        private JwtDecoder jwtDecoder;

        private User rider;

        private SimulationGatewayImpl gateway;


        @BeforeEach
        void setUp() {

            jdbc =
                    mock(JdbcTemplate.class);

            properties =
                    new SimulationProperties();

            properties.setEnabled(true);

            userRepository =
                    mock(UserRepository.class);

            orderService =
                    mock(OrderService.class);

            routeService =
                    mock(OrderPickupRouteService.class);

            confirmationService =
                    mock(DeliveryConfirmationService.class);

            jwtService =
                    mock(JwtService.class);

            jwtDecoder =
                    mock(JwtDecoder.class);

            rider =
                    mock(User.class);


            when(rider.isEnabled())
                    .thenReturn(true);

            when(rider.getRole())
                    .thenReturn(Role.RIDER);

            when(rider.getEmail())
                    .thenReturn(
                            "demo-rider-test@tomato.invalid"
                    );


            when(userRepository.findById(RIDER_ID))
                    .thenReturn(Optional.of(rider));


            when(jdbc.queryForObject(
                    anyString(),
                    eq(Boolean.class),
                    eq(RIDER_ID)
            )).thenReturn(true);


            when(jdbc.queryForObject(
                    anyString(),
                    eq(Boolean.class),
                    eq(ORDER_ID),
                    eq(RIDER_ID),
                    anyString()
            )).thenReturn(true);


            when(routeService.hasPickupRoute(ORDER_ID))
                    .thenReturn(true);


            gateway =
                    new SimulationGatewayImpl(
                            jdbc,
                            properties,
                            userRepository,
                            mock(RiderLocationService.class),
                            mock(RiderOfferService.class),
                            orderService,
                            jwtService,
                            jwtDecoder,
                            confirmationService,
                            routeService
                    );
        }


        // TEST 1

        @Test
        void shouldKeepParentOrderReadyAfterIntermediatePickup() {

            PickupStop firstStop =
                    stop(
                            1,
                            RESTAURANT_ONE,
                            "Restaurant One",
                            FIRST_LAT,
                            FIRST_LNG,
                            false
                    );

            when(routeService.getNextStop(ORDER_ID))
                    .thenReturn(Optional.of(firstStop));

            when(routeService.collectStop(
                    ORDER_ID,
                    RIDER_ID,
                    1
            )).thenReturn(true);

            when(routeService.allCollected(ORDER_ID))
                    .thenReturn(false);


            gateway.markPickedUp(
                    RIDER_ID,
                    ORDER_ID
            );


            verify(routeService).collectStop(
                    ORDER_ID,
                    RIDER_ID,
                    1
            );

            verify(orderService, never())
                    .updateStatus(
                            eq(ORDER_ID),
                            eq(OrderStatus.PICKED_UP),
                            any(Jwt.class)
                    );

            verifyNoInteractions(confirmationService);
        }


        // TEST 2

        @Test
        void shouldMarkOrderPickedUpOnlyAfterFinalRestaurant() {

            PickupStop finalStop =
                    stop(
                            3,
                            RESTAURANT_THREE,
                            "Restaurant Three",
                            THIRD_LAT,
                            THIRD_LNG,
                            false
                    );

            Jwt jwt =
                    mock(Jwt.class);


            when(routeService.getNextStop(ORDER_ID))
                    .thenReturn(Optional.of(finalStop));

            when(routeService.collectStop(
                    ORDER_ID,
                    RIDER_ID,
                    3
            )).thenReturn(true);

            when(routeService.allCollected(ORDER_ID))
                    .thenReturn(true);

            when(jwtService.generateToken(rider))
                    .thenReturn("internal-rider-token");

            when(jwtDecoder.decode("internal-rider-token"))
                    .thenReturn(jwt);


            gateway.markPickedUp(
                    RIDER_ID,
                    ORDER_ID
            );


            verify(routeService).collectStop(
                    ORDER_ID,
                    RIDER_ID,
                    3
            );

            verify(orderService, times(1))
                    .updateStatus(
                            ORDER_ID,
                            OrderStatus.PICKED_UP,
                            jwt
                    );
        }


        // TEST 3

        @Test
        void shouldRejectDeliveryWhenRestaurantPickupsRemain() {

            when(routeService.allCollected(ORDER_ID))
                    .thenReturn(false);


            ResponseStatusException exception =
                    assertThrows(
                            ResponseStatusException.class,
                            () -> gateway.markDelivered(
                                    RIDER_ID,
                                    ORDER_ID
                            )
                    );


            assertEquals(
                    HttpStatus.CONFLICT,
                    exception.getStatusCode()
            );

            assertEquals(
                    "Complete all restaurant pickups before delivery",
                    exception.getReason()
            );

            verifyNoInteractions(confirmationService);

            verifyNoInteractions(orderService);
        }


        // TEST 4

        @Test
        void shouldTriggerArrivalConfirmationAfterAllPickups() {

            when(routeService.allCollected(ORDER_ID))
                    .thenReturn(true);


            gateway.markDelivered(
                    RIDER_ID,
                    ORDER_ID
            );


            verify(confirmationService, times(1))
                    .markArrived(
                            ORDER_ID,
                            RIDER_ID
                    );

            verify(orderService, never())
                    .updateStatus(
                            eq(ORDER_ID),
                            eq(OrderStatus.DELIVERED),
                            any(Jwt.class)
                    );
        }
    }


    // =====================================================
    // AUTONOMOUS RIDER TESTS
    //
    // Verify actual movement orchestration,
    // waiting behavior and route progression.
    // =====================================================

    @Nested
    class AutonomousSimulationTests {

        private SimulatedRiderRepository repository;

        private RiderMovementService movementService;

        private SimulationPickupWaitService waitService;

        private SimulationGateway gateway;

        private ObjectProvider<SimulationGateway> provider;

        private SimulationProperties properties;

        private AutonomousRiderService service;


        @BeforeEach
        @SuppressWarnings("unchecked")
        void setUp() {

            repository =
                    mock(SimulatedRiderRepository.class);

            movementService =
                    mock(RiderMovementService.class);

            waitService =
                    mock(SimulationPickupWaitService.class);

            gateway =
                    mock(SimulationGateway.class);

            provider =
                    mock(ObjectProvider.class);


            properties =
                    new SimulationProperties();

            properties.setEnabled(true);

            properties.setTickMillis(5000);

            properties.setSpeedMultiplier(5.0);

            properties.setArrivalToleranceMeters(30.0);


            when(provider.getIfAvailable())
                    .thenReturn(gateway);


            service =
                    new AutonomousRiderService(
                            repository,
                            movementService,
                            properties,
                            provider,
                            waitService
                    );
        }


        private void prepareRider(
                double lat,
                double lng,
                SimulationState state,
                UUID activeOrder
        ) {

            SimulatedRider rider =
                    new SimulatedRider(
                            RIDER_ID,
                            true,
                            lat,
                            lng,
                            25.0,
                            state,
                            activeOrder,
                            null
                    );


            when(repository.findForUpdate(RIDER_ID))
                    .thenReturn(Optional.of(rider));
        }


        private void prepareMovement(
                double targetLat,
                double targetLng,
                double resultLat,
                double resultLng,
                boolean arrived
        ) {

            when(movementService.moveTowards(
                    anyDouble(),
                    anyDouble(),
                    eq(targetLat),
                    eq(targetLng),
                    anyDouble(),
                    anyDouble(),
                    anyDouble(),
                    anyDouble()
            )).thenReturn(
                    new RiderMovementService.MovementResult(
                            resultLat,
                            resultLng,
                            arrived,
                            arrived ? 0.0 : 0.25
                    )
            );
        }


        // TEST 5

        @Test
        void shouldInitializeNewRiderAtFirstRestaurant() {

            prepareRider(
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    SimulationState.IDLE,
                    null
            );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(
                                    task(
                                            DeliveryStatus.READY,
                                            1,
                                            FIRST_LAT,
                                            FIRST_LNG
                                    )
                            )
                    );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    1
            )).thenReturn(Optional.empty());


            service.processTick(RIDER_ID);


            verify(waitService).begin(
                    RIDER_ID,
                    ORDER_ID,
                    1
            );

            verify(repository).update(
                    RIDER_ID,
                    FIRST_LAT,
                    FIRST_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );

            verify(gateway).publishLocation(
                    RIDER_ID,
                    FIRST_LAT,
                    FIRST_LNG
            );

            verifyNoInteractions(movementService);

            verify(gateway, never())
                    .markPickedUp(any(), any());
        }


        // TEST 6

        @Test
        void shouldMoveTowardsNextRestaurantInsteadOfCustomer() {

            prepareRider(
                    FIRST_LAT,
                    FIRST_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(
                                    task(
                                            DeliveryStatus.READY,
                                            2,
                                            SECOND_LAT,
                                            SECOND_LNG
                                    )
                            )
                    );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    2
            )).thenReturn(Optional.empty());


            double newLat = 28.9915;

            double newLng = 77.7115;


            prepareMovement(
                    SECOND_LAT,
                    SECOND_LNG,
                    newLat,
                    newLng,
                    false
            );


            service.processTick(RIDER_ID);


            verify(movementService)
                    .moveTowards(
                            eq(FIRST_LAT),
                            eq(FIRST_LNG),
                            eq(SECOND_LAT),
                            eq(SECOND_LNG),
                            anyDouble(),
                            anyDouble(),
                            anyDouble(),
                            anyDouble()
                    );

            verify(repository).update(
                    RIDER_ID,
                    newLat,
                    newLng,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );

            verify(gateway).publishLocation(
                    RIDER_ID,
                    newLat,
                    newLng
            );

            verify(gateway, never())
                    .markPickedUp(any(), any());

            verify(gateway, never())
                    .markDelivered(any(), any());
        }


        // TEST 7

        @Test
        void shouldStartPickupWaitingWhenRiderReachesSecondRestaurant() {

            prepareRider(
                    FIRST_LAT,
                    FIRST_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(
                                    task(
                                            DeliveryStatus.READY,
                                            2,
                                            SECOND_LAT,
                                            SECOND_LNG
                                    )
                            )
                    );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    2
            )).thenReturn(Optional.empty());


            prepareMovement(
                    SECOND_LAT,
                    SECOND_LNG,
                    SECOND_LAT,
                    SECOND_LNG,
                    true
            );


            service.processTick(RIDER_ID);


            verify(waitService, times(1))
                    .begin(
                            RIDER_ID,
                            ORDER_ID,
                            2
                    );

            verify(repository).update(
                    RIDER_ID,
                    SECOND_LAT,
                    SECOND_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );

            verify(gateway).publishLocation(
                    RIDER_ID,
                    SECOND_LAT,
                    SECOND_LNG
            );

            verify(gateway, never())
                    .markPickedUp(any(), any());
        }


        // TEST 8

        @Test
        void shouldKeepRiderStationaryDuringTwentyFiveSecondPickupWait() {

            prepareRider(
                    SECOND_LAT,
                    SECOND_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );


            DeliveryTask secondRestaurant =
                    task(
                            DeliveryStatus.READY,
                            2,
                            SECOND_LAT,
                            SECOND_LNG
                    );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(secondRestaurant)
                    );


            PickupWait activeWait =
                    new PickupWait(
                            RIDER_ID,
                            ORDER_ID,
                            2,
                            Instant.now().minusSeconds(5)
                    );


            assertEquals(
                    25L,
                    SimulationPickupWaitService.PICKUP_WAIT_SECONDS
            );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    2
            )).thenReturn(Optional.of(activeWait));


            service.processTick(RIDER_ID);


            verifyNoInteractions(movementService);

            verify(gateway).publishLocation(
                    RIDER_ID,
                    SECOND_LAT,
                    SECOND_LNG
            );

            verify(repository).update(
                    RIDER_ID,
                    SECOND_LAT,
                    SECOND_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );

            verify(gateway, never())
                    .markPickedUp(any(), any());

            verify(waitService, never())
                    .clear(any(), any(), any());
        }


        // TEST 9

        @Test
        void shouldContinueToThirdRestaurantAfterSecondPickup() {

            prepareRider(
                    SECOND_LAT,
                    SECOND_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );


            DeliveryTask secondRestaurant =
                    task(
                            DeliveryStatus.READY,
                            2,
                            SECOND_LAT,
                            SECOND_LNG
                    );

            DeliveryTask thirdRestaurant =
                    task(
                            DeliveryStatus.READY,
                            3,
                            THIRD_LAT,
                            THIRD_LNG
                    );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(secondRestaurant),
                            Optional.of(thirdRestaurant)
                    );


            PickupWait completedWait =
                    new PickupWait(
                            RIDER_ID,
                            ORDER_ID,
                            2,
                            Instant.now().minusSeconds(30)
                    );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    2
            )).thenReturn(
                    Optional.of(completedWait)
            );


            service.processTick(RIDER_ID);


            verify(gateway, times(1))
                    .markPickedUp(
                            RIDER_ID,
                            ORDER_ID
                    );

            verify(waitService).clear(
                    RIDER_ID,
                    ORDER_ID,
                    2
            );

            verify(repository).update(
                    RIDER_ID,
                    SECOND_LAT,
                    SECOND_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );

            verify(gateway, never())
                    .markDelivered(any(), any());

            verifyNoInteractions(movementService);
        }


        // TEST 10

        @Test
        void shouldMoveTowardsCustomerAfterFinalRestaurantPickup() {

            prepareRider(
                    THIRD_LAT,
                    THIRD_LNG,
                    SimulationState.MOVING_TO_PICKUP,
                    ORDER_ID
            );


            DeliveryTask finalRestaurant =
                    task(
                            DeliveryStatus.READY,
                            3,
                            THIRD_LAT,
                            THIRD_LNG
                    );

            DeliveryTask deliveryTask =
                    task(
                            DeliveryStatus.PICKED_UP,
                            3,
                            THIRD_LAT,
                            THIRD_LNG
                    );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(finalRestaurant),
                            Optional.of(deliveryTask)
                    );


            PickupWait completedWait =
                    new PickupWait(
                            RIDER_ID,
                            ORDER_ID,
                            3,
                            Instant.now().minusSeconds(30)
                    );


            when(waitService.find(
                    RIDER_ID,
                    ORDER_ID,
                    3
            )).thenReturn(
                    Optional.of(completedWait)
            );


            service.processTick(RIDER_ID);


            verify(gateway).markPickedUp(
                    RIDER_ID,
                    ORDER_ID
            );

            verify(waitService).clear(
                    RIDER_ID,
                    ORDER_ID,
                    3
            );

            verify(repository).update(
                    RIDER_ID,
                    THIRD_LAT,
                    THIRD_LNG,
                    SimulationState.MOVING_TO_CUSTOMER,
                    ORDER_ID
            );

            verify(gateway, never())
                    .markDelivered(any(), any());
        }


        // TEST 11

        @Test
        void shouldTriggerArrivalAndHoldRiderAtCustomerDestination() {

            prepareRider(
                    THIRD_LAT,
                    THIRD_LNG,
                    SimulationState.MOVING_TO_CUSTOMER,
                    ORDER_ID
            );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(
                                    task(
                                            DeliveryStatus.PICKED_UP,
                                            3,
                                            THIRD_LAT,
                                            THIRD_LNG
                                    )
                            )
                    );


            prepareMovement(
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    true
            );


            service.processTick(RIDER_ID);


            verify(gateway, times(1))
                    .markDelivered(
                            RIDER_ID,
                            ORDER_ID
                    );

            verify(repository).update(
                    RIDER_ID,
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    SimulationState.MOVING_TO_CUSTOMER,
                    ORDER_ID
            );

            verify(gateway).publishLocation(
                    RIDER_ID,
                    DELIVERY_LAT,
                    DELIVERY_LNG
            );


            verify(repository, never())
                    .update(
                            eq(RIDER_ID),
                            anyDouble(),
                            anyDouble(),
                            eq(SimulationState.IDLE),
                            isNull()
                    );
        }


        // TEST 12

        @Test
        void shouldNotReturnToRestaurantWhileOtpConfirmationIsPending() {

            prepareRider(
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    SimulationState.MOVING_TO_CUSTOMER,
                    ORDER_ID
            );


            when(gateway.findAssignedDemoOrder(RIDER_ID))
                    .thenReturn(
                            Optional.of(
                                    task(
                                            DeliveryStatus.AWAITING_CONFIRMATION,
                                            3,
                                            THIRD_LAT,
                                            THIRD_LNG
                                    )
                            )
                    );


            service.processTick(RIDER_ID);


            verifyNoInteractions(movementService);

            verify(repository).update(
                    RIDER_ID,
                    DELIVERY_LAT,
                    DELIVERY_LNG,
                    SimulationState.MOVING_TO_CUSTOMER,
                    ORDER_ID
            );

            verify(gateway).publishLocation(
                    RIDER_ID,
                    DELIVERY_LAT,
                    DELIVERY_LNG
            );

            verify(gateway, never())
                    .markPickedUp(any(), any());

            verify(gateway, never())
                    .markDelivered(any(), any());
        }
    }


    // =====================================================
    // ROUTE METRICS TESTS
    //
    // Verify remaining pickup count, next destination,
    // estimated time and remaining route distance.
    // =====================================================

    @Nested
    class RouteMetricsTests {

        private final PickupRouteMetrics metricsService =
                new PickupRouteMetrics();


        // TEST 13

        @Test
        void shouldExcludeCompletedRestaurantStopsFromRemainingRoute() {

            PickupStop collectedFirst =
                    stop(
                            1,
                            RESTAURANT_ONE,
                            "Restaurant One",
                            FIRST_LAT,
                            FIRST_LNG,
                            true
                    );

            PickupStop pendingSecond =
                    stop(
                            2,
                            RESTAURANT_TWO,
                            "Restaurant Two",
                            SECOND_LAT,
                            SECOND_LNG,
                            false
                    );

            PickupStop pendingThird =
                    stop(
                            3,
                            RESTAURANT_THREE,
                            "Restaurant Three",
                            THIRD_LAT,
                            THIRD_LNG,
                            false
                    );


            PickupRouteMetrics.Metrics metrics =
                    metricsService.calculate(
                            List.of(
                                    pendingThird,
                                    collectedFirst,
                                    pendingSecond
                            ),
                            FIRST_LAT,
                            FIRST_LNG,
                            25.0,
                            DELIVERY_LAT,
                            DELIVERY_LNG,
                            false,
                            false
                    );


            assertEquals(
                    3,
                    metrics.totalPickups()
            );

            assertEquals(
                    1,
                    metrics.completedPickups()
            );

            assertEquals(
                    Integer.valueOf(2),
                    metrics.currentStopNumber()
            );

            assertEquals(
                    "Restaurant Two",
                    metrics.currentRestaurantName()
            );

            assertEquals(
                    Double.valueOf(SECOND_LAT),
                    metrics.targetLat()
            );

            assertEquals(
                    Double.valueOf(SECOND_LNG),
                    metrics.targetLng()
            );

            assertTrue(
                    metrics.remainingDistanceKm() > 0
            );

            assertTrue(
                    metrics.estimatedRemainingSeconds() > 0
            );

            assertEquals(
                    "MOVING_TO_RESTAURANT",
                    metrics.deliveryPhase()
            );


            PickupStop collectedSecond =
                    stop(
                            2,
                            RESTAURANT_TWO,
                            "Restaurant Two",
                            SECOND_LAT,
                            SECOND_LNG,
                            true
                    );


            PickupRouteMetrics.Metrics afterSecondPickup =
                    metricsService.calculate(
                            List.of(
                                    collectedFirst,
                                    collectedSecond,
                                    pendingThird
                            ),
                            SECOND_LAT,
                            SECOND_LNG,
                            25.0,
                            DELIVERY_LAT,
                            DELIVERY_LNG,
                            false,
                            false
                    );


            assertEquals(
                    2,
                    afterSecondPickup.completedPickups()
            );

            assertEquals(
                    Integer.valueOf(3),
                    afterSecondPickup.currentStopNumber()
            );

            assertEquals(
                    "Restaurant Three",
                    afterSecondPickup.currentRestaurantName()
            );

            assertTrue(
                    afterSecondPickup.remainingDistanceKm()
                            < metrics.remainingDistanceKm()
            );

            assertTrue(
                    afterSecondPickup.estimatedRemainingSeconds()
                            < metrics.estimatedRemainingSeconds()
            );
        }


        // TEST 14

        @Test
        void shouldStopDistanceAndEtaAfterCustomerArrival() {

            List<PickupStop> completedRoute =
                    List.of(
                            stop(
                                    1,
                                    RESTAURANT_ONE,
                                    "Restaurant One",
                                    FIRST_LAT,
                                    FIRST_LNG,
                                    true
                            ),
                            stop(
                                    2,
                                    RESTAURANT_TWO,
                                    "Restaurant Two",
                                    SECOND_LAT,
                                    SECOND_LNG,
                                    true
                            ),
                            stop(
                                    3,
                                    RESTAURANT_THREE,
                                    "Restaurant Three",
                                    THIRD_LAT,
                                    THIRD_LNG,
                                    true
                            )
                    );


            PickupRouteMetrics.Metrics arrived =
                    metricsService.calculate(
                            completedRoute,
                            DELIVERY_LAT,
                            DELIVERY_LNG,
                            0.0,
                            DELIVERY_LAT,
                            DELIVERY_LNG,
                            true,
                            false
                    );


            assertEquals(
                    3,
                    arrived.completedPickups()
            );

            assertEquals(
                    Double.valueOf(0.0),
                    arrived.remainingDistanceKm()
            );

            assertEquals(
                    Long.valueOf(0L),
                    arrived.estimatedRemainingSeconds()
            );

            assertEquals(
                    "AWAITING_CONFIRMATION",
                    arrived.deliveryPhase()
            );

            assertNull(
                    arrived.currentRestaurantName()
            );


            // Even if the latest rider coordinates later change,
            // a completed order must not calculate a return route.

            PickupRouteMetrics.Metrics delivered =
                    metricsService.calculate(
                            completedRoute,
                            FIRST_LAT,
                            FIRST_LNG,
                            30.0,
                            DELIVERY_LAT,
                            DELIVERY_LNG,
                            false,
                            true
                    );


            assertEquals(
                    Double.valueOf(0.0),
                    delivered.remainingDistanceKm()
            );

            assertEquals(
                    Long.valueOf(0L),
                    delivered.estimatedRemainingSeconds()
            );

            assertEquals(
                    "DELIVERED",
                    delivered.deliveryPhase()
            );

            assertNull(
                    delivered.currentStopNumber()
            );
        }
    }
}