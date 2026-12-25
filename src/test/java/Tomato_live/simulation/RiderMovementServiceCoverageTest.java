package Tomato_live.simulation;

import Tomato_live.dispatch.optimization.RouteOptimizationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RiderMovementServiceCoverageTest {

    private RouteOptimizationService routeService;

    private RiderMovementService service;

    private static final double LAT = 28.9845;

    private static final double LNG = 77.7064;

    @BeforeEach
    void setUp() {

        routeService = new RouteOptimizationService();

        service = new RiderMovementService(routeService);
    }

    @Test
    void shouldDetectExistingArrival() {

        var result = service.moveTowards(
                LAT,
                LNG,
                LAT,
                LNG,
                25,
                5,
                1,
                30
        );

        assertTrue(result.arrived());

        assertEquals(LAT, result.lat());

        assertEquals(LNG, result.lng());

        assertEquals(
                0.0,
                result.remainingDistanceKm()
        );
    }

    @Test
    void shouldReachDestinationWithinArrivalTolerance() {

        var result = service.moveTowards(
                LAT,
                LNG,
                LAT + 0.0001,
                LNG,
                25,
                0,
                1,
                30
        );

        assertTrue(result.arrived());

        assertEquals(
                LAT + 0.0001,
                result.lat()
        );
    }

    @Test
    void shouldReachDestinationWithinCurrentTick() {

        var result = service.moveTowards(
                LAT,
                LNG,
                LAT + 0.001,
                LNG,
                30,
                120,
                1,
                0
        );

        assertTrue(result.arrived());

        assertEquals(
                0.0,
                result.remainingDistanceKm()
        );
    }

    @Test
    void shouldMoveRiderTowardsDestination() {

        double targetLat = LAT + 0.05;

        double before = routeService.distanceKm(
                LAT,
                LNG,
                targetLat,
                LNG
        );

        var result = service.moveTowards(
                LAT,
                LNG,
                targetLat,
                LNG,
                25,
                5,
                1,
                10
        );

        assertFalse(result.arrived());

        assertTrue(result.lat() > LAT);

        assertTrue(
                result.remainingDistanceKm() < before
        );
    }

    @Test
    void shouldNotMoveWhenElapsedTimeIsZero() {

        var result = service.moveTowards(
                LAT,
                LNG,
                LAT + 0.05,
                LNG,
                25,
                0,
                1,
                0
        );

        assertFalse(result.arrived());

        assertEquals(
                LAT,
                result.lat(),
                0.000001
        );

        assertEquals(
                LNG,
                result.lng(),
                0.000001
        );
    }

    @Test
    void shouldMoveFasterWithSimulationMultiplier() {

        double targetLat = LAT + 0.1;

        var normal = service.moveTowards(
                LAT, LNG,
                targetLat, LNG,
                25, 5, 1, 0
        );

        var accelerated = service.moveTowards(
                LAT, LNG,
                targetLat, LNG,
                25, 5, 5, 0
        );

        assertTrue(
                accelerated.remainingDistanceKm()
                        < normal.remainingDistanceKm()
        );
    }

    @Test
    void shouldNeverOvershootDestination() {

        double targetLat = LAT + 0.001;

        double targetLng = LNG + 0.001;

        var result = service.moveTowards(
                LAT,
                LNG,
                targetLat,
                targetLng,
                100,
                3600,
                5,
                0
        );

        assertTrue(result.arrived());

        assertEquals(targetLat, result.lat());

        assertEquals(targetLng, result.lng());
    }

    @Test
    void shouldNormalizeLongitudeCrossingDateLine() {

        var result = service.moveTowards(
                0,
                179.999,
                0,
                -179.95,
                60,
                20,
                1,
                0
        );

        assertFalse(result.arrived());

        assertTrue(result.lng() >= -180);

        assertTrue(result.lng() <= 180);

        assertTrue(result.lng() < 0);
    }

    @Test
    void shouldEventuallyReachDestinationAcrossMultipleTicks() {

        double currentLat = LAT;

        double currentLng = LNG;

        double targetLat = LAT + 0.01;

        double targetLng = LNG + 0.01;

        boolean arrived = false;

        for (int tick = 0; tick < 200; tick++) {

            var result = service.moveTowards(
                    currentLat,
                    currentLng,
                    targetLat,
                    targetLng,
                    25,
                    5,
                    5,
                    10
            );

            currentLat = result.lat();

            currentLng = result.lng();

            if (result.arrived()) {

                arrived = true;

                break;
            }
        }

        assertTrue(arrived);

        assertEquals(
                targetLat,
                currentLat,
                0.000001
        );

        assertEquals(
                targetLng,
                currentLng,
                0.000001
        );
    }

    @Test
    void shouldRejectInvalidMovementParameters() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.moveTowards(
                        LAT, LNG,
                        LAT + 1, LNG,
                        0, 5, 1, 0
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.moveTowards(
                        LAT, LNG,
                        LAT + 1, LNG,
                        25, -1, 1, 0
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.moveTowards(
                        LAT, LNG,
                        LAT + 1, LNG,
                        25, 5, 0, 0
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.moveTowards(
                        LAT, LNG,
                        LAT + 1, LNG,
                        25, 5, 1, -1
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.moveTowards(
                        LAT, LNG,
                        LAT + 1, LNG,
                        Double.NaN, 5, 1, 0
                )
        );
    }
}