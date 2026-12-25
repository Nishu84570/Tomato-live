package Tomato_live.integration;

import org.junit.jupiter.api.Test;

import org.springframework.dao.DataIntegrityViolationException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

class RiderCapacityIntegrationTest
        extends IntegrationTestConfiguration {

    @Test
    void shouldReserveAvailableCapacity() {

        UUID rider = createRider(2);

        assertTrue(reserveSlot(rider));

        assertEquals(1, occupiedSlots(rider));
    }

    @Test
    void shouldRejectReservationWhenCapacityIsFull() {

        UUID rider = createRider(2);

        assertTrue(reserveSlot(rider));

        assertTrue(reserveSlot(rider));

        assertFalse(reserveSlot(rider));

        assertEquals(2, occupiedSlots(rider));
    }

    @Test
    void shouldPreventCapacityOverflowAtDatabaseLevel() {

        UUID rider = createRider(2);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbc.update(
                        """
                        UPDATE rider_profiles
                        SET occupied_slots = 3
                        WHERE user_id = ?
                        """,
                        rider
                )
        );

        assertEquals(0, occupiedSlots(rider));
    }

    @Test
    void shouldPreventNegativeCapacityUsage() {

        UUID rider = createRider(2);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbc.update(
                        """
                        UPDATE rider_profiles
                        SET occupied_slots = -1
                        WHERE user_id = ?
                        """,
                        rider
                )
        );

        assertEquals(0, occupiedSlots(rider));
    }

    @Test
    void shouldHandleTenConcurrentReservationRequests()
            throws Exception {

        UUID rider = createRider(2);

        List<Callable<Boolean>> tasks =
                new ArrayList<>();

        for (int i = 0; i < 10; i++) {

            tasks.add(() -> reserveSlot(rider));
        }

        List<Boolean> results =
                runConcurrently(tasks);

        long successfulReservations =
                results.stream()
                        .filter(Boolean.TRUE::equals)
                        .count();

        assertEquals(2L, successfulReservations);

        assertEquals(2, occupiedSlots(rider));
    }

    @Test
    void shouldReleaseCapacityAfterDelivery() {

        UUID rider = createRider(1);

        assertTrue(reserveSlot(rider));

        assertFalse(reserveSlot(rider));

        assertTrue(releaseSlot(rider));

        assertEquals(0, occupiedSlots(rider));

        assertTrue(reserveSlot(rider));
    }

    @Test
    void shouldPreventDoubleRelease() {

        UUID rider = createRider(1);

        assertTrue(reserveSlot(rider));

        assertTrue(releaseSlot(rider));

        assertFalse(releaseSlot(rider));

        assertEquals(0, occupiedSlots(rider));
    }

    @Test
    void shouldNotReserveUnavailableRider() {

        UUID rider = createRider(2);

        jdbc.update(
                """
                UPDATE rider_profiles
                SET available = FALSE
                WHERE user_id = ?
                """,
                rider
        );

        assertFalse(reserveSlot(rider));

        assertEquals(0, occupiedSlots(rider));
    }

    @Test
    void shouldRollbackReservationWhenTransactionFails() {

        UUID rider = createRider(2);

        assertThrows(
                IllegalStateException.class,
                () -> transaction.executeWithoutResult(
                        status -> {

                            assertTrue(reserveSlot(rider));

                            throw new IllegalStateException(
                                    "Simulated dispatch failure"
                            );
                        }
                )
        );

        assertEquals(0, occupiedSlots(rider));
    }

    @Test
    void shouldPreventConcurrentDoubleRelease()
            throws Exception {

        UUID rider = createRider(1);

        assertTrue(reserveSlot(rider));

        List<Boolean> results = runConcurrently(
                List.of(
                        () -> releaseSlot(rider),
                        () -> releaseSlot(rider)
                )
        );

        assertEquals(
                1L,
                results.stream()
                        .filter(Boolean.TRUE::equals)
                        .count()
        );

        assertEquals(0, occupiedSlots(rider));
    }

    private boolean reserveSlot(UUID riderId) {

        return jdbc.update(
                """
                UPDATE rider_profiles
                SET occupied_slots = occupied_slots + 1
                WHERE user_id = ?
                  AND available = TRUE
                  AND occupied_slots < capacity
                """,
                riderId
        ) == 1;
    }

    private boolean releaseSlot(UUID riderId) {

        return jdbc.update(
                """
                UPDATE rider_profiles
                SET occupied_slots = occupied_slots - 1
                WHERE user_id = ?
                  AND occupied_slots > 0
                """,
                riderId
        ) == 1;
    }

    private int occupiedSlots(UUID riderId) {

        return jdbc.queryForObject(
                """
                SELECT occupied_slots
                FROM rider_profiles
                WHERE user_id = ?
                """,
                Integer.class,
                riderId
        );
    }
}