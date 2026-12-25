package Tomato_live.dispatch.optimization;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RiderScoringServiceCoverageTest {

    private final RiderScoringService service =
            new RiderScoringService();

    @Test
    void shouldCalculateScoreForFreeRider() {

        var rider = candidate(
                true, 2, 0, 1.5, 0, false
        );

        assertTrue(service.isEligible(rider));

        assertEquals(

                1.5,

                service.calculateScore(rider),

                0.000001
        );
    }

    @Test
    void shouldIncludeWorkloadAndDetourCosts() {

        var rider = candidate(
                true, 2, 1, 1.0, 2.0, true
        );

        assertEquals(

                2.9,

                service.calculateScore(rider),

                0.000001
        );
    }

    @Test
    void shouldRejectOfflineAndFullRiders() {

        assertIneligible(

                candidate(
                        false, 2, 0, 1, 0, false
                )
        );

        assertIneligible(

                candidate(
                        true, 2, 2, 1, 0, true
                )
        );
    }

    @Test
    void shouldRejectInvalidCapacityAndActiveOrders() {

        assertIneligible(

                candidate(
                        true, 0, 0, 1, 0, false
                )
        );

        assertIneligible(

                candidate(
                        true, 2, -1, 1, 0, false
                )
        );
    }

    @Test
    void shouldRejectInvalidDistancesAndDetours() {

        for (double value : new double[]{

                -1,

                Double.NaN,

                Double.POSITIVE_INFINITY

        }) {

            assertIneligible(

                    candidate(
                            true, 2, 0,
                            value, 0, false
                    )
            );

            assertIneligible(

                    candidate(
                            true, 2, 1,
                            1, value, true
                    )
            );
        }
    }

    @Test
    void shouldRejectMissingCandidateOrRiderId() {

        assertIneligible(null);

        assertIneligible(

                new RiderScoringService.RiderCandidate(

                        null,

                        true,

                        2,

                        0,

                        1,

                        0,

                        false
                )
        );
    }

    @Test
    void shouldRejectIncompatibleBatchCandidate() {

        assertIneligible(

                candidate(
                        true, 2, 1, 1, 0, false
                )
        );
    }

    @Test
    void shouldPreserveNearestRiderPriority() {

        var nearer = candidate(

                true, 2, 1,

                0.5, 1.0, true
        );

        var farther = candidate(

                true, 2, 0,

                1.0, 0, false
        );

        assertTrue(

                service.calculateScore(nearer)

                        > service.calculateScore(farther)
        );

        var ranked = service.rank(

                List.of(farther, nearer)
        );

        assertEquals(

                nearer.riderId(),

                ranked.getFirst().candidate().riderId()
        );
    }

    @Test
    void shouldPreferLowerScoreForEqualDistance() {

        var busy = candidate(
                true, 2, 1, 1, 1, true
        );

        var free = candidate(
                true, 2, 0, 1, 0, false
        );

        var ranked = service.rank(
                List.of(busy, free)
        );

        assertEquals(

                free.riderId(),

                ranked.getFirst().candidate().riderId()
        );
    }

    @Test
    void shouldUseDeterministicUuidTieBreaking() {

        UUID smaller = UUID.fromString(
                "00000000-0000-0000-0000-000000000001"
        );

        UUID larger = UUID.fromString(
                "00000000-0000-0000-0000-000000000002"
        );

        var first = new RiderScoringService.RiderCandidate(
                larger, true, 2, 0, 1, 0, false
        );

        var second = new RiderScoringService.RiderCandidate(
                smaller, true, 2, 0, 1, 0, false
        );

        var ranked = service.rank(
                List.of(first, second)
        );

        assertEquals(

                smaller,

                ranked.getFirst().candidate().riderId()
        );
    }

    @Test
    void shouldFilterIneligibleRidersFromRankings() {

        var free = candidate(
                true, 2, 0, 1, 0, false
        );

        var offline = candidate(
                false, 2, 0, 0.1, 0, false
        );

        var full = candidate(
                true, 1, 1, 0.1, 0, true
        );

        var ranked = service.rank(

                Arrays.asList(
                        free,
                        offline,
                        full,
                        null
                )
        );

        assertEquals(1, ranked.size());

        assertEquals(

                free.riderId(),

                ranked.getFirst().candidate().riderId()
        );
    }

    private void assertIneligible(

            RiderScoringService.RiderCandidate candidate

    ) {

        assertFalse(service.isEligible(candidate));

        assertEquals(

                Double.POSITIVE_INFINITY,

                service.calculateScore(candidate)
        );
    }

    private RiderScoringService.RiderCandidate candidate(

            boolean online,

            int capacity,

            int activeOrders,

            double distance,

            double detour,

            boolean compatible

    ) {

        return new RiderScoringService.RiderCandidate(

                UUID.randomUUID(),

                online,

                capacity,

                activeOrders,

                distance,

                detour,

                compatible
        );
    }
}