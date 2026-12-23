package Tomato_live.dispatch.optimization;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class RiderScoringService {

    public double calculateScore(
            RiderCandidate rider
    ) {

        if (!isEligible(rider)) {

            return Double.POSITIVE_INFINITY;
        }

        // Lower score means a better candidate.

        double distanceCost =

                rider.distanceToPickupKm();

        double workloadCost =

                rider.activeOrders() * 0.40;

        double detourCost =

                rider.existingOrderDetourKm() * 0.75;

        return distanceCost

                + workloadCost

                + detourCost;
    }


    public boolean isEligible(
            RiderCandidate rider
    ) {

        return rider != null

                && rider.riderId() != null

                && rider.online()

                && rider.capacity() > 0

                && rider.activeOrders() >= 0

                && rider.activeOrders() < rider.capacity()

                && Double.isFinite(
                        rider.distanceToPickupKm()
                )

                && rider.distanceToPickupKm() >= 0

                && Double.isFinite(
                        rider.existingOrderDetourKm()
                )

                && rider.existingOrderDetourKm() >= 0

                && (
                        rider.activeOrders() == 0

                        || rider.batchCompatible()
                );
    }


    public List<ScoredRider> rank(
            List<RiderCandidate> candidates
    ) {

        return candidates.stream()

                .filter(this::isEligible)

                .map(candidate -> new ScoredRider(

                        candidate,

                        calculateScore(candidate)
                ))

                // Preserve nearest-rider priority.
                .sorted(

                        Comparator.comparingDouble(

                                (ScoredRider rider) ->

                                        rider.candidate()
                                                .distanceToPickupKm()
                        )

                        .thenComparingDouble(
                                ScoredRider::score
                        )

                        .thenComparing(
                                rider -> rider.candidate()
                                        .riderId()
                        )
                )

                .toList();
    }


    public record RiderCandidate(

            UUID riderId,

            boolean online,

            int capacity,

            int activeOrders,

            double distanceToPickupKm,

            double existingOrderDetourKm,

            boolean batchCompatible

    ) {
    }


    public record ScoredRider(

            RiderCandidate candidate,

            double score

    ) {
    }
}