package Tomato_live.dispatch.optimization;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RouteOptimizationServiceCoverageTest {

    private final RouteOptimizationService service =
            new RouteOptimizationService();

    @Test
    void shouldReturnZeroDistanceForSameCoordinates() {

        assertEquals(

                0.0,

                service.distanceKm(
                        28.0, 77.0,
                        28.0, 77.0
                ),

                0.000001
        );
    }

    @Test
    void shouldCalculateKnownGeographicalDistance() {

        double distance = service.distanceKm(
                0.0, 0.0,
                0.0, 1.0
        );

        assertEquals(
                111.195,
                distance,
                0.01
        );
    }

    @Test
    void shouldCalculateSymmetricDistance() {

        double forward = service.distanceKm(
                28.0, 77.0,
                28.02, 77.03
        );

        double backward = service.distanceKm(
                28.02, 77.03,
                28.0, 77.0
        );

        assertEquals(
                forward,
                backward,
                0.000001
        );
    }

    @Test
    void shouldRejectInvalidCoordinates() {

        assertThrows(

                IllegalArgumentException.class,

                () -> service.distanceKm(
                        91, 0, 0, 0
                )
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> service.distanceKm(
                        0, 0, 0, 181
                )
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> service.distanceKm(
                        Double.NaN, 0, 0, 0
                )
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> service.distanceKm(
                        0, Double.POSITIVE_INFINITY, 0, 0
                )
        );
    }

    @Test
    void shouldCalculateApproximateRoadDistance() {

        var from = point(28.0, 77.0);

        var to = point(28.01, 77.0);

        double geographicDistance = service.distanceKm(

                from.lat(),

                from.lng(),

                to.lat(),

                to.lng()
        );

        assertEquals(

                geographicDistance * 1.30,

                service.roadDistanceKm(from, to),

                0.000001
        );
    }

    @Test
    void shouldCalculateTravelDuration() {

        assertEquals(
                3600L,
                service.travelSeconds(25)
        );

        assertEquals(
                720L,
                service.travelSeconds(5)
        );

        assertEquals(
                0L,
                service.travelSeconds(0)
        );
    }

    @Test
    void shouldRejectInvalidTravelDistance() {

        for (double distance : new double[]{

                -1,

                Double.NaN,

                Double.POSITIVE_INFINITY,

                Double.NEGATIVE_INFINITY

        }) {

            assertThrows(

                    IllegalArgumentException.class,

                    () -> service.travelSeconds(distance)
            );
        }
    }

    @Test
    void shouldEvaluateCompatibleBatchOnSameRoute() {

        var rider = point(28.0, 77.0);

        var pickup = point(28.005, 77.0);

        var existing = point(28.01, 77.0);

        var destination = point(28.015, 77.0);

        var route = service.evaluateBatch(

                rider,

                existing,

                pickup,

                destination
        );

        assertEquals(

                0.0,

                route.existingOrderDetourKm(),

                0.000001
        );

        assertTrue(
                route.additionalDistanceKm() > 0
        );

        assertTrue(

                route.existingOrderDelaySeconds() >= 60

                && route.existingOrderDelaySeconds() <= 61
        );

        assertTrue(

                route.combinedDistanceKm()

                        > route.originalDistanceKm()
        );
    }

    @Test
    void shouldDetectDetourForPickupInOppositeDirection() {

        var route = service.evaluateBatch(

                point(28.0, 77.0),

                point(28.02, 77.0),

                point(27.99, 77.0),

                point(28.03, 77.0)
        );

        assertTrue(

                route.existingOrderDetourKm() > 0
        );

        assertTrue(

                route.existingOrderDelaySeconds() > 60
        );

        assertTrue(

                route.combinedDistanceKm()

                        > route.originalDistanceKm()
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