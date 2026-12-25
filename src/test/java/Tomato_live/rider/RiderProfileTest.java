package Tomato_live.rider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RiderProfileTest {

    private RiderProfile rider;

    @BeforeEach
    void setUp() {

        rider = new RiderProfile(
                UUID.randomUUID(),
                2
        );
    }

    @Test
    void shouldCreateRiderWithEmptyCapacity() {

        assertEquals(2, rider.getCapacity());

        assertEquals(0, rider.getOccupiedSlots());

        assertEquals(2, rider.getRemainingCapacity());

        assertTrue(rider.hasFreeCapacity());

        assertTrue(rider.isAvailable());
    }

    @Test
    void shouldReserveOneSlot() {

        rider.reserveSlot();

        assertEquals(1, rider.getOccupiedSlots());

        assertEquals(1, rider.getRemainingCapacity());

        assertTrue(rider.hasFreeCapacity());
    }

    @Test
    void shouldReserveMultipleSlotsWithinCapacity() {

        rider.reserveSlot();

        rider.reserveSlot();

        assertEquals(2, rider.getOccupiedSlots());

        assertEquals(0, rider.getRemainingCapacity());

        assertFalse(rider.hasFreeCapacity());
    }

    @Test
    void shouldPreventCapacityOverflow() {

        rider.reserveSlot();

        rider.reserveSlot();

        assertThrows(
                IllegalStateException.class,
                rider::reserveSlot
        );

        assertEquals(2, rider.getOccupiedSlots());
    }

    @Test
    void shouldReleaseReservedSlot() {

        rider.reserveSlot();

        rider.releaseSlot();

        assertEquals(0, rider.getOccupiedSlots());

        assertEquals(2, rider.getRemainingCapacity());

        assertTrue(rider.hasFreeCapacity());
    }

    @Test
    void shouldPreventNegativeOccupiedSlots() {

        assertThrows(
                IllegalStateException.class,
                rider::releaseSlot
        );

        assertEquals(0, rider.getOccupiedSlots());
    }

    @Test
    void shouldNotReserveUnavailableRider() {

        rider.setAvailable(false);

        assertFalse(rider.hasFreeCapacity());

        assertThrows(
                IllegalStateException.class,
                rider::reserveSlot
        );
    }

    @Test
    void shouldReleaseSlotEvenWhenRiderIsUnavailable() {

        rider.reserveSlot();

        rider.setAvailable(false);

        rider.releaseSlot();

        assertEquals(0, rider.getOccupiedSlots());

        assertFalse(rider.hasFreeCapacity());
    }

    @Test
    void shouldBecomeAvailableAfterReleasingCapacity() {

        rider.reserveSlot();

        rider.reserveSlot();

        assertFalse(rider.hasFreeCapacity());

        rider.releaseSlot();

        assertTrue(rider.hasFreeCapacity());

        assertEquals(1, rider.getRemainingCapacity());
    }

    @Test
    void shouldRejectZeroCapacity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new RiderProfile(
                        UUID.randomUUID(),
                        0
                )
        );
    }

    @Test
    void shouldRejectNegativeCapacity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new RiderProfile(
                        UUID.randomUUID(),
                        -1
                )
        );
    }

    @Test
    void shouldSupportSingleOrderRider() {

        RiderProfile singleOrderRider =
                new RiderProfile(
                        UUID.randomUUID(),
                        1
                );

        singleOrderRider.reserveSlot();

        assertFalse(
                singleOrderRider.hasFreeCapacity()
        );

        assertThrows(
                IllegalStateException.class,
                singleOrderRider::reserveSlot
        );

        singleOrderRider.releaseSlot();

        assertTrue(
                singleOrderRider.hasFreeCapacity()
        );
    }
}