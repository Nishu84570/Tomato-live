package Tomato_live.dispatch.optimization;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BatchingPolicyServiceTest {

    @Mock
    private RouteOptimizationService routeService;

    private BatchingPolicyService batchingService;

    private RouteOptimizationService.Point riderLocation;

    private RouteOptimizationService.Point existingDestination;

    private RouteOptimizationService.Point newPickup;

    private RouteOptimizationService.Point newDestination;

    @BeforeEach
    void setUp() {

        batchingService =
                new BatchingPolicyService(routeService);

        riderLocation =
                new RouteOptimizationService.Point(
                        28.9845,
                        77.7064
                );

        existingDestination =
                new RouteOptimizationService.Point(
                        28.9900,
                        77.7100
                );

        newPickup =
                new RouteOptimizationService.Point(
                        28.9850,
                        77.7070
                );

        newDestination =
                new RouteOptimizationService.Point(
                        28.9920,
                        77.7120
                );
    }

    @Test
    void shouldAllowFreeRider() {

        var result = batchingService.evaluate(
                createRequest(2, 0, false)
        );

        assertTrue(result.allowed());

        assertEquals(
                "FREE_RIDER",
                result.reason()
        );

        verifyNoInteractions(routeService);
    }

    @Test
    void shouldRejectFullCapacity() {

        var result = batchingService.evaluate(
                createRequest(2, 2, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "CAPACITY_FULL",
                result.reason()
        );

        verifyNoInteractions(routeService);
    }

    @Test
    void shouldRejectInvalidCapacity() {

        var result = batchingService.evaluate(
                createRequest(0, 0, false)
        );

        assertFalse(result.allowed());

        assertEquals(
                "INVALID_CAPACITY",
                result.reason()
        );
    }

    @Test
    void shouldRejectNegativeActiveOrders() {

        var result = batchingService.evaluate(
                createRequest(2, -1, false)
        );

        assertFalse(result.allowed());

        assertEquals(
                "INVALID_CAPACITY",
                result.reason()
        );
    }

    @Test
    void shouldRejectMoreThanTwoBatchedOrders() {

        var result = batchingService.evaluate(
                createRequest(4, 2, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "BATCH_LIMIT_REACHED",
                result.reason()
        );
    }

    @Test
    void shouldRejectWhenExistingOrderIsNotPickedUp() {

        var result = batchingService.evaluate(
                createRequest(2, 1, false)
        );

        assertFalse(result.allowed());

        assertEquals(
                "EXISTING_ORDER_NOT_PICKED_UP",
                result.reason()
        );

        verifyNoInteractions(routeService);
    }

    @Test
    void shouldRejectMissingLocation() {

        var request =
                new BatchingPolicyService.BatchRequest(
                        2,
                        1,
                        true,
                        null,
                        existingDestination,
                        newPickup,
                        newDestination
                );

        var result =
                batchingService.evaluate(request);

        assertFalse(result.allowed());

        assertEquals(
                "LOCATION_UNAVAILABLE",
                result.reason()
        );
    }

    @Test
    void shouldRejectDistantPickup() {

        when(
                routeService.roadDistanceKm(
                        riderLocation,
                        newPickup
                )
        ).thenReturn(2.5);

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "PICKUP_TOO_FAR",
                result.reason()
        );

        verify(
                routeService,
                never()
        ).evaluateBatch(
                any(),
                any(),
                any(),
                any()
        );
    }

    @Test
    void shouldRejectIncompatibleDestinations() {

        mockDistances(1.0, 3.5);

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "DESTINATIONS_NOT_COMPATIBLE",
                result.reason()
        );
    }

    @Test
    void shouldRejectExcessiveAdditionalDistance() {

        mockDistances(1.0, 2.0);

        mockRoute(
                5.0,
                1.0,
                180
        );

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "EXCESSIVE_EXTRA_DISTANCE",
                result.reason()
        );
    }

    @Test
    void shouldRejectExcessiveExistingOrderDelay() {

        mockDistances(1.0, 2.0);

        mockRoute(
                3.0,
                1.0,
                301
        );

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertFalse(result.allowed());

        assertEquals(
                "EXISTING_ORDER_DELAY",
                result.reason()
        );
    }

    @Test
    void shouldAllowCompatibleDeliveryRoute() {

        mockDistances(1.0, 2.0);

        mockRoute(
                2.5,
                0.5,
                120
        );

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertTrue(result.allowed());

        assertEquals(
                "COMPATIBLE_ROUTE",
                result.reason()
        );

        assertEquals(
                0.5,
                result.detourKm(),
                0.0001
        );

        assertEquals(
                120,
                result.estimatedDelaySeconds()
        );
    }

    @Test
    void shouldAllowExactPolicyBoundaries() {

        mockDistances(2.0, 3.0);

        mockRoute(
                4.0,
                1.0,
                300
        );

        var result = batchingService.evaluate(
                createRequest(2, 1, true)
        );

        assertTrue(result.allowed());

        assertEquals(
                "COMPATIBLE_ROUTE",
                result.reason()
        );
    }

    @Test
    void shouldCallRouteEvaluationWithCorrectCoordinates() {

        mockDistances(1.0, 2.0);

        mockRoute(
                2.0,
                0.5,
                100
        );

        batchingService.evaluate(
                createRequest(2, 1, true)
        );

        verify(routeService).evaluateBatch(
                riderLocation,
                existingDestination,
                newPickup,
                newDestination
        );
    }

    private BatchingPolicyService.BatchRequest createRequest(
            int capacity,
            int activeOrders,
            boolean pickedUp
    ) {

        return new BatchingPolicyService.BatchRequest(
                capacity,
                activeOrders,
                pickedUp,
                riderLocation,
                existingDestination,
                newPickup,
                newDestination
        );
    }

    private void mockDistances(
            double pickupDistance,
            double destinationDistance
    ) {

        when(
                routeService.roadDistanceKm(
                        riderLocation,
                        newPickup
                )
        ).thenReturn(pickupDistance);

        when(
                routeService.roadDistanceKm(
                        existingDestination,
                        newDestination
                )
        ).thenReturn(destinationDistance);
    }

    private void mockRoute(
            double additionalDistance,
            double existingDetour,
            long existingDelaySeconds
    ) {

        var route =
                new RouteOptimizationService.RouteEvaluation(
                        3.0,
                        3.0 + additionalDistance,
                        additionalDistance,
                        existingDetour,
                        existingDelaySeconds,
                        900
                );

        when(
                routeService.evaluateBatch(
                        riderLocation,
                        existingDestination,
                        newPickup,
                        newDestination
                )
        ).thenReturn(route);
    }
}