package Tomato_live.dispatch.optimization;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BatchingPolicyServiceCoverageTest {

    private final RouteOptimizationService routeService =
            new RouteOptimizationService();

    private final BatchingPolicyService policy =
            new BatchingPolicyService(routeService);

    private final RouteOptimizationService.Point rider =
            point(28.0, 77.0);

    private final RouteOptimizationService.Point existing =
            point(28.01, 77.0);

    private final RouteOptimizationService.Point pickup =
            point(28.005, 77.0);

    private final RouteOptimizationService.Point destination =
            point(28.015, 77.0);

    @Test
    void shouldRejectInvalidCapacity() {

        assertRejected(

                policy.evaluate(request(0, 0, false)),

                "INVALID_CAPACITY"
        );
    }

    @Test
    void shouldRejectNegativeActiveOrders() {

        assertRejected(

                policy.evaluate(request(2, -1, false)),

                "INVALID_CAPACITY"
        );
    }

    @Test
    void shouldRejectRiderWithNoFreeCapacity() {

        assertRejected(

                policy.evaluate(request(1, 1, true)),

                "CAPACITY_FULL"
        );
    }

    @Test
    void shouldRejectThirdOrderEvenWithHigherCapacity() {

        assertRejected(

                policy.evaluate(request(3, 2, true)),

                "BATCH_LIMIT_REACHED"
        );
    }

    @Test
    void shouldAllowFreeRiderWithoutBatching() {

        var decision = policy.evaluate(

                request(2, 0, false)
        );

        assertTrue(decision.allowed());

        assertEquals(
                "FREE_RIDER",
                decision.reason()
        );

        assertEquals(
                0L,
                decision.estimatedDelaySeconds()
        );
    }

    @Test
    void shouldRejectExistingOrderNotYetPickedUp() {

        assertRejected(

                policy.evaluate(request(2, 1, false)),

                "EXISTING_ORDER_NOT_PICKED_UP"
        );
    }

    @Test
    void shouldRejectMissingLocationInformation() {

        var missingLocations = new BatchingPolicyService.BatchRequest[]{

                new BatchingPolicyService.BatchRequest(
                        2, 1, true,
                        null, existing, pickup, destination
                ),

                new BatchingPolicyService.BatchRequest(
                        2, 1, true,
                        rider, null, pickup, destination
                ),

                new BatchingPolicyService.BatchRequest(
                        2, 1, true,
                        rider, existing, null, destination
                ),

                new BatchingPolicyService.BatchRequest(
                        2, 1, true,
                        rider, existing, pickup, null
                )
        };

        for (var request : missingLocations) {

            assertRejected(

                    policy.evaluate(request),

                    "LOCATION_UNAVAILABLE"
            );
        }
    }

    @Test
    void shouldRejectDistantPickup() {

        var request = new BatchingPolicyService.BatchRequest(

                2,

                1,

                true,

                rider,

                existing,

                point(28.10, 77.0),

                destination
        );

        assertRejected(

                policy.evaluate(request),

                "PICKUP_TOO_FAR"
        );
    }

    @Test
    void shouldRejectIncompatibleDeliveryDestinations() {

        var request = new BatchingPolicyService.BatchRequest(

                2,

                1,

                true,

                rider,

                existing,

                pickup,

                point(28.20, 77.0)
        );

        assertRejected(

                policy.evaluate(request),

                "DESTINATIONS_NOT_COMPATIBLE"
        );
    }

    @Test
    void shouldRejectExcessiveExtraRouteDistance() {

        var mockRoute = mock(RouteOptimizationService.class);

        when(mockRoute.roadDistanceKm(any(), any()))

                .thenReturn(1.0);

        when(mockRoute.evaluateBatch(
                any(), any(), any(), any()
        )).thenReturn(

                new RouteOptimizationService.RouteEvaluation(

                        2.0,

                        6.1,

                        4.1,

                        0.5,

                        100,

                        900
                )
        );

        var service = new BatchingPolicyService(mockRoute);

        assertRejected(

                service.evaluate(request(2, 1, true)),

                "EXCESSIVE_EXTRA_DISTANCE"
        );
    }

    @Test
    void shouldRejectBatchThatDelaysExistingCustomerTooMuch() {

        var mockRoute = mock(RouteOptimizationService.class);

        when(mockRoute.roadDistanceKm(any(), any()))

                .thenReturn(1.0);

        when(mockRoute.evaluateBatch(
                any(), any(), any(), any()
        )).thenReturn(

                new RouteOptimizationService.RouteEvaluation(

                        2.0,

                        5.0,

                        3.0,

                        2.0,

                        301,

                        700
                )
        );

        var service = new BatchingPolicyService(mockRoute);

        assertRejected(

                service.evaluate(request(2, 1, true)),

                "EXISTING_ORDER_DELAY"
        );
    }

    @Test
    void shouldAllowCompatibleBatchAtPolicyBoundary() {

        var mockRoute = mock(RouteOptimizationService.class);

        when(mockRoute.roadDistanceKm(rider, pickup))

                .thenReturn(2.0);

        when(mockRoute.roadDistanceKm(existing, destination))

                .thenReturn(3.0);

        when(mockRoute.evaluateBatch(
                rider, existing, pickup, destination
        )).thenReturn(

                new RouteOptimizationService.RouteEvaluation(

                        3.0,

                        7.0,

                        4.0,

                        1.0,

                        300,

                        1000
                )
        );

        var service = new BatchingPolicyService(mockRoute);

        var decision = service.evaluate(

                request(2, 1, true)
        );

        assertTrue(decision.allowed());

        assertEquals(
                "COMPATIBLE_ROUTE",
                decision.reason()
        );

        assertEquals(
                300L,
                decision.estimatedDelaySeconds()
        );
    }

    @Test
    void shouldAllowTwoOrdersOnCompatibleRealRoute() {

        var decision = policy.evaluate(

                request(2, 1, true)
        );

        assertTrue(decision.allowed());

        assertEquals(
                "COMPATIBLE_ROUTE",
                decision.reason()
        );

        assertTrue(

                decision.estimatedDelaySeconds() <= 300
        );
    }

    private BatchingPolicyService.BatchRequest request(

            int capacity,

            int activeOrders,

            boolean pickedUp

    ) {

        return new BatchingPolicyService.BatchRequest(

                capacity,

                activeOrders,

                pickedUp,

                rider,

                existing,

                pickup,

                destination
        );
    }

    private void assertRejected(

            BatchingPolicyService.BatchDecision decision,

            String reason

    ) {

        assertFalse(decision.allowed());

        assertEquals(reason, decision.reason());

        assertEquals(
                0.0,
                decision.detourKm(),
                0.000001
        );

        assertEquals(
                0L,
                decision.estimatedDelaySeconds()
        );
    }

    private RouteOptimizationService.Point point(

            double lat,

            double lng

    ) {

        return new RouteOptimizationService.Point(
                lat,
                lng
        );
    }
}