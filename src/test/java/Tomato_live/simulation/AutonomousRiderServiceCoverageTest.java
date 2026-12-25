package Tomato_live.simulation;

import Tomato_live.simulation.AutonomousRiderService.DeliveryStatus;
import Tomato_live.simulation.AutonomousRiderService.DeliveryTask;
import Tomato_live.simulation.AutonomousRiderService.PendingOffer;
import Tomato_live.simulation.AutonomousRiderService.SimulationGateway;

import Tomato_live.simulation.SimulatedRiderRepository.SimulatedRider;
import Tomato_live.simulation.SimulatedRiderRepository.SimulationState;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutonomousRiderServiceCoverageTest {

    @Mock
    private SimulatedRiderRepository repository;

    @Mock
    private RiderMovementService movementService;

    @Mock
    private ObjectProvider<SimulationGateway> gatewayProvider;

    @Mock
    private SimulationGateway gateway;

    private SimulationProperties properties;

    private AutonomousRiderService service;

    private UUID riderId;
    private UUID orderId;
    private UUID offerId;

    private static final double LAT = 28.9845;
    private static final double LNG = 77.7064;

    private static final double PICKUP_LAT = 28.9900;
    private static final double PICKUP_LNG = 77.7100;

    private static final double DELIVERY_LAT = 29.0000;
    private static final double DELIVERY_LNG = 77.7200;

    @BeforeEach
    void setUp() {

        properties = new SimulationProperties();

        properties.setEnabled(true);

        properties.setTickMillis(5000);

        properties.setSpeedMultiplier(5.0);

        properties.setArrivalToleranceMeters(30.0);

        properties.setOfferAcceptanceDelaySeconds(3);

        service = new AutonomousRiderService(
                repository,
                movementService,
                properties,
                gatewayProvider
        );

        riderId = UUID.randomUUID();

        orderId = UUID.randomUUID();

        offerId = UUID.randomUUID();
    }

    @Test
    void shouldSkipTickWhenSimulationIsDisabled() {

        properties.setEnabled(false);

        service.processTick(riderId);

        verifyNoInteractions(
                repository,
                gatewayProvider,
                movementService,
                gateway
        );
    }

    @Test
    void shouldSkipTickWhenGatewayIsUnavailable() {

        when(gatewayProvider.getIfAvailable())
                .thenReturn(null);

        service.processTick(riderId);

        verifyNoInteractions(
                repository,
                movementService,
                gateway
        );
    }

    @Test
    void shouldReportSimulationIntegrationAvailability() {

        when(gatewayProvider.getIfAvailable())
                .thenReturn(gateway);

        assertTrue(service.isIntegrationReady());
    }

    @Test
    void shouldSkipMissingRider() {

        when(gatewayProvider.getIfAvailable())
                .thenReturn(gateway);

        when(repository.findForUpdate(riderId))
                .thenReturn(Optional.empty());

        service.processTick(riderId);

        verifyNoInteractions(gateway, movementService);
    }

    @Test
    void shouldPreventDuplicateSimulationTick() {

        prepareRider(
                rider(Instant.now())
        );

        service.processTick(riderId);

        verifyNoInteractions(gateway, movementService);

        verify(repository, never()).update(
                any(),
                anyDouble(),
                anyDouble(),
                any(),
                any()
        );
    }

    @Test
    void shouldKeepRiderIdleWithoutAvailableOffers() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.empty());

        when(gateway.findPendingDemoOffer(riderId))
                .thenReturn(Optional.empty());

        service.processTick(riderId);

        verify(gateway).publishLocation(
                riderId,
                LAT,
                LNG
        );

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.IDLE,
                null
        );

        verify(gateway, never())
                .acceptOffer(any(), any());
    }

    @Test
    void shouldNotAcceptExpiredOffer() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.empty());

        var expired = new PendingOffer(
                offerId,
                orderId,
                Instant.now().minusSeconds(60),
                Instant.now().minusSeconds(30)
        );

        when(gateway.findPendingDemoOffer(riderId))
                .thenReturn(Optional.of(expired));

        service.processTick(riderId);

        verify(gateway, never())
                .acceptOffer(any(), any());

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.IDLE,
                null
        );
    }

    @Test
    void shouldWaitForOfferAcceptanceDelay() {

        prepareRider(rider(null));

        properties.setOfferAcceptanceDelaySeconds(60);

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.empty());

        var pending = new PendingOffer(
                offerId,
                orderId,
                Instant.now(),
                Instant.now().plusSeconds(30)
        );

        when(gateway.findPendingDemoOffer(riderId))
                .thenReturn(Optional.of(pending));

        service.processTick(riderId);

        verify(gateway, never())
                .acceptOffer(any(), any());

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.IDLE,
                null
        );
    }

    @Test
    void shouldAcceptOfferAndStartMovingToPickup() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(
                        Optional.empty(),
                        Optional.of(
                                task(DeliveryStatus.READY)
                        )
                );

        when(gateway.findPendingDemoOffer(riderId))
                .thenReturn(
                        Optional.of(validOffer())
                );

        service.processTick(riderId);

        verify(gateway).acceptOffer(
                riderId,
                offerId
        );

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.MOVING_TO_PICKUP,
                orderId
        );
    }

    @Test
    void shouldRemainIdleWhenAcceptedOrderIsUnavailable() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.empty());

        when(gateway.findPendingDemoOffer(riderId))
                .thenReturn(
                        Optional.of(validOffer())
                );

        service.processTick(riderId);

        verify(gateway).acceptOffer(
                riderId,
                offerId
        );

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.IDLE,
                null
        );
    }

    @Test
    void shouldMoveTowardsRestaurantWithoutPrematurePickup() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.of(
                        task(DeliveryStatus.READY)
                ));

        var movement =
                new RiderMovementService.MovementResult(
                        LAT + 0.001,
                        LNG + 0.001,
                        false,
                        0.5
                );

        prepareMovement(
                PICKUP_LAT,
                PICKUP_LNG,
                movement
        );

        service.processTick(riderId);

        verify(gateway).publishLocation(
                riderId,
                movement.lat(),
                movement.lng()
        );

        verify(gateway, never())
                .markPickedUp(any(), any());

        verify(repository).update(
                riderId,
                movement.lat(),
                movement.lng(),
                SimulationState.MOVING_TO_PICKUP,
                orderId
        );
    }

    @Test
    void shouldAutomaticallyMarkFoodPickedUp() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(
                        Optional.of(task(DeliveryStatus.READY)),
                        Optional.of(task(DeliveryStatus.PICKED_UP))
                );

        prepareMovement(
                PICKUP_LAT,
                PICKUP_LNG,
                new RiderMovementService.MovementResult(
                        PICKUP_LAT,
                        PICKUP_LNG,
                        true,
                        0
                )
        );

        service.processTick(riderId);

        verify(gateway).markPickedUp(
                riderId,
                orderId
        );

        verify(repository).update(
                riderId,
                PICKUP_LAT,
                PICKUP_LNG,
                SimulationState.MOVING_TO_CUSTOMER,
                orderId
        );
    }

    @Test
    void shouldMoveTowardsCustomerWithoutPrematureDelivery() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.of(
                        task(DeliveryStatus.PICKED_UP)
                ));

        var movement =
                new RiderMovementService.MovementResult(
                        LAT + 0.001,
                        LNG + 0.001,
                        false,
                        1.0
                );

        prepareMovement(
                DELIVERY_LAT,
                DELIVERY_LNG,
                movement
        );

        service.processTick(riderId);

        verify(gateway, never())
                .markDelivered(any(), any());

        verify(repository).update(
                riderId,
                movement.lat(),
                movement.lng(),
                SimulationState.MOVING_TO_CUSTOMER,
                orderId
        );
    }

    @Test
    void shouldHoldAtDestinationUntilOtpConfirmation() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.of(
                        task(DeliveryStatus.PICKED_UP)
                ));

        prepareMovement(
                DELIVERY_LAT,
                DELIVERY_LNG,
                new RiderMovementService.MovementResult(
                        DELIVERY_LAT,
                        DELIVERY_LNG,
                        true,
                        0
                )
        );

        service.processTick(riderId);

        verify(gateway).markDelivered(
                riderId,
                orderId
        );

        verify(repository).update(
                riderId,
                DELIVERY_LAT,
                DELIVERY_LNG,
                SimulationState.MOVING_TO_CUSTOMER,
                orderId
        );

        verify(repository, never()).update(
                eq(riderId),
                anyDouble(),
                anyDouble(),
                eq(SimulationState.IDLE),
                isNull()
        );
    }

    @Test
    void shouldResetRiderAfterTerminalOrder() {

        prepareRider(rider(null));

        when(gateway.findAssignedDemoOrder(riderId))
                .thenReturn(Optional.of(
                        task(DeliveryStatus.TERMINAL)
                ));

        service.processTick(riderId);

        verify(repository).update(
                riderId,
                LAT,
                LNG,
                SimulationState.IDLE,
                null
        );

        verifyNoInteractions(movementService);
    }

    private void prepareRider(SimulatedRider rider) {

        when(gatewayProvider.getIfAvailable())
                .thenReturn(gateway);

        when(repository.findForUpdate(riderId))
                .thenReturn(Optional.of(rider));
    }

    private SimulatedRider rider(Instant lastTick) {

        return new SimulatedRider(
                riderId,
                true,
                LAT,
                LNG,
                25.0,
                SimulationState.IDLE,
                null,
                lastTick
        );
    }

    private PendingOffer validOffer() {

        return new PendingOffer(
                offerId,
                orderId,
                Instant.now().minusSeconds(10),
                Instant.now().plusSeconds(20)
        );
    }

    private DeliveryTask task(DeliveryStatus status) {

        return new DeliveryTask(
                orderId,
                status,
                PICKUP_LAT,
                PICKUP_LNG,
                DELIVERY_LAT,
                DELIVERY_LNG
        );
    }

    private void prepareMovement(
            double targetLat,
            double targetLng,
            RiderMovementService.MovementResult movement
    ) {

        double distanceKm =
                Tomato_live.common.GeoDistanceUtil.distanceInKm(
                        LAT,
                        LNG,
                        targetLat,
                        targetLng
                );

        boolean pickup =
                targetLat == PICKUP_LAT
                        && targetLng == PICKUP_LNG;

        double expectedSpeed = pickup

                ? AdaptiveRiderSpeed.pickupSpeed(
                        distanceKm,
                        25.0,
                        5.0,
                        true,
                        null,
                        null
                )

                : AdaptiveRiderSpeed.deliverySpeed(
                        distanceKm,
                        25.0,
                        5.0
                );

        when(movementService.moveTowards(
                eq(LAT),
                eq(LNG),
                eq(targetLat),
                eq(targetLng),
                eq(expectedSpeed),
                eq(5.0),
                eq(5.0),
                eq(30.0)
        )).thenReturn(movement);
    }
}