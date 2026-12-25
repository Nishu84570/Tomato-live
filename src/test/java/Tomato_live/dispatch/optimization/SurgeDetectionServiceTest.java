package Tomato_live.dispatch.optimization;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SurgeDetectionServiceTest {

    private SurgeDetectionService surgeService;

    @BeforeEach
    void setUp() {

        surgeService =
                new SurgeDetectionService();
    }

    @Test
    void shouldReturnNormalSurgeForLowDemand() {

        var result =
                surgeService.analyze(2, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.NORMAL,
                result.level()
        );

        assertEquals(
                0.2,
                result.demandRatio(),
                0.0001
        );

        assertEquals(
                3.0,
                result.recommendedRadiusKm(),
                0.0001
        );
    }

    @Test
    void shouldReturnModerateSurge() {

        var result =
                surgeService.analyze(6, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.MODERATE,
                result.level()
        );

        assertEquals(
                5.0,
                result.recommendedRadiusKm(),
                0.0001
        );
    }

    @Test
    void shouldReturnHighSurge() {

        var result =
                surgeService.analyze(15, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.HIGH,
                result.level()
        );

        assertEquals(
                8.0,
                result.recommendedRadiusKm(),
                0.0001
        );
    }

    @Test
    void shouldReturnCriticalSurge() {

        var result =
                surgeService.analyze(25, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.CRITICAL,
                result.level()
        );

        assertEquals(
                12.0,
                result.recommendedRadiusKm(),
                0.0001
        );
    }

    @Test
    void shouldReturnCriticalWhenNoCapacityIsAvailable() {

        var result =
                surgeService.analyze(5, 10, 0);

        assertEquals(
                SurgeDetectionService.SurgeLevel.CRITICAL,
                result.level()
        );
    }

    @Test
    void shouldReturnNormalWhenNoOrdersAreWaiting() {

        var result =
                surgeService.analyze(0, 0, 0);

        assertEquals(
                SurgeDetectionService.SurgeLevel.NORMAL,
                result.level()
        );

        assertEquals(
                0.0,
                result.demandRatio(),
                0.0001
        );
    }

    @Test
    void shouldHandleModerateBoundary() {

        var result =
                surgeService.analyze(5, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.MODERATE,
                result.level()
        );
    }

    @Test
    void shouldHandleHighBoundary() {

        var result =
                surgeService.analyze(10, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.HIGH,
                result.level()
        );
    }

    @Test
    void shouldHandleCriticalBoundary() {

        var result =
                surgeService.analyze(20, 10, 10);

        assertEquals(
                SurgeDetectionService.SurgeLevel.CRITICAL,
                result.level()
        );
    }

    @Test
    void shouldUseAvailableSlotsInsteadOfRiderCount() {

        var result =
                surgeService.analyze(10, 5, 20);

        assertEquals(
                0.5,
                result.demandRatio(),
                0.0001
        );

        assertEquals(
                SurgeDetectionService.SurgeLevel.MODERATE,
                result.level()
        );
    }

    @Test
    void shouldPreserveInputMetrics() {

        var result =
                surgeService.analyze(12, 8, 15);

        assertEquals(12, result.waitingOrders());

        assertEquals(8, result.onlineRiders());

        assertEquals(15, result.availableSlots());
    }

    @Test
    void shouldRejectNegativeWaitingOrders() {

        assertThrows(
                IllegalArgumentException.class,
                () -> surgeService.analyze(-1, 10, 10)
        );
    }

    @Test
    void shouldRejectNegativeOnlineRiders() {

        assertThrows(
                IllegalArgumentException.class,
                () -> surgeService.analyze(10, -1, 10)
        );
    }

    @Test
    void shouldRejectNegativeAvailableSlots() {

        assertThrows(
                IllegalArgumentException.class,
                () -> surgeService.analyze(10, 10, -1)
        );
    }
}