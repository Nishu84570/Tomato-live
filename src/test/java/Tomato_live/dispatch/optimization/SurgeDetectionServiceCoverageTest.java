package Tomato_live.dispatch.optimization;

import Tomato_live.dispatch.optimization.SurgeDetectionService.SurgeLevel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SurgeDetectionServiceCoverageTest {

    private final SurgeDetectionService service =
            new SurgeDetectionService();

    @Test
    void shouldReturnNormalForLowDemand() {

        var snapshot = service.analyze(
                2,
                10,
                10
        );

        assertEquals(
                SurgeLevel.NORMAL,
                snapshot.level()
        );

        assertEquals(
                3.0,
                snapshot.recommendedRadiusKm(),
                0.000001
        );

        assertEquals(
                0.2,
                snapshot.demandRatio(),
                0.000001
        );
    }

    @Test
    void shouldReturnModerateAtHalfCapacityDemand() {

        var snapshot = service.analyze(
                5,
                10,
                10
        );

        assertEquals(
                SurgeLevel.MODERATE,
                snapshot.level()
        );

        assertEquals(
                5.0,
                snapshot.recommendedRadiusKm(),
                0.000001
        );
    }

    @Test
    void shouldReturnHighWhenDemandEqualsAvailableSlots() {

        var snapshot = service.analyze(
                10,
                10,
                10
        );

        assertEquals(
                SurgeLevel.HIGH,
                snapshot.level()
        );

        assertEquals(
                8.0,
                snapshot.recommendedRadiusKm(),
                0.000001
        );
    }

    @Test
    void shouldReturnCriticalWhenDemandDoublesCapacity() {

        var snapshot = service.analyze(
                20,
                10,
                10
        );

        assertEquals(
                SurgeLevel.CRITICAL,
                snapshot.level()
        );

        assertEquals(
                12.0,
                snapshot.recommendedRadiusKm(),
                0.000001
        );
    }

    @Test
    void shouldReturnCriticalWhenNoSlotsAreAvailable() {

        var snapshot = service.analyze(
                1,
                0,
                0
        );

        assertEquals(
                SurgeLevel.CRITICAL,
                snapshot.level()
        );

        assertTrue(
                Double.isFinite(snapshot.demandRatio())
        );
    }

    @Test
    void shouldReturnNormalWhenThereIsNoDemand() {

        var snapshot = service.analyze(
                0,
                0,
                0
        );

        assertEquals(
                SurgeLevel.NORMAL,
                snapshot.level()
        );

        assertEquals(
                0.0,
                snapshot.demandRatio(),
                0.000001
        );
    }

    @Test
    void shouldRejectNegativeMetrics() {

        assertThrows(

                IllegalArgumentException.class,

                () -> service.analyze(-1, 10, 10)
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> service.analyze(10, -1, 10)
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> service.analyze(10, 10, -1)
        );
    }

    @Test
    void shouldPreserveInputMetricsInSnapshot() {

        var snapshot = service.analyze(
                200,
                100,
                50
        );

        assertEquals(
                200,
                snapshot.waitingOrders()
        );

        assertEquals(
                100,
                snapshot.onlineRiders()
        );

        assertEquals(
                50,
                snapshot.availableSlots()
        );

        assertEquals(
                4.0,
                snapshot.demandRatio(),
                0.000001
        );

        assertEquals(
                SurgeLevel.CRITICAL,
                snapshot.level()
        );
    }
}