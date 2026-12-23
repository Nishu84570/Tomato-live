package Tomato_live.dispatch.optimization;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DispatchOptimizationService {

    private final RouteOptimizationService routeService;

    private final SurgeDetectionService surgeService;

    private final RiderScoringService scoringService;

    private final BatchingPolicyService batchingService;


    public DispatchOptimizationService(

            RouteOptimizationService routeService,

            SurgeDetectionService surgeService,

            RiderScoringService scoringService,

            BatchingPolicyService batchingService

    ) {

        this.routeService = routeService;

        this.surgeService = surgeService;

        this.scoringService = scoringService;

        this.batchingService = batchingService;
    }


    // Calculate the required local search radius.

    public SurgeDetectionService.SurgeSnapshot
    calculateSurge(

            int waitingOrders,

            int onlineRiders,

            int availableSlots

    ) {

        return surgeService.analyze(

                waitingOrders,

                onlineRiders,

                availableSlots
        );
    }


    // Rank eligible riders using current location
    // and active delivery information.

    public List<RiderScoringService.ScoredRider>
    rankRiders(

            OrderRoute order,

            List<RiderSnapshot> riders,

            double searchRadiusKm,

            boolean batchingEnabled

    ) {

        List<RiderScoringService.RiderCandidate>
                candidates = new ArrayList<>();

        for (RiderSnapshot rider : riders) {

            if (!rider.online()
                    || rider.location() == null
                    || rider.activeOrders() < 0
                    || rider.activeOrders()
                    >= rider.capacity()) {

                continue;
            }

            double distance = routeService.distanceKm(

                    rider.location().lat(),

                    rider.location().lng(),

                    order.pickup().lat(),

                    order.pickup().lng()
            );

            if (distance > searchRadiusKm) {

                continue;
            }

            double detour = 0;

            boolean compatible = false;

            if (rider.activeOrders() > 0) {

                if (!batchingEnabled) {

                    continue;
                }

                var decision = batchingService.evaluate(

                        new BatchingPolicyService.BatchRequest(

                                rider.capacity(),

                                rider.activeOrders(),

                                rider.existingOrderPickedUp(),

                                rider.location(),

                                rider.existingDestination(),

                                order.pickup(),

                                order.destination()
                        )
                );

                if (!decision.allowed()) {

                    continue;
                }

                compatible = true;

                detour = decision.detourKm();
            }

            candidates.add(

                    new RiderScoringService.RiderCandidate(

                            rider.riderId(),

                            rider.online(),

                            rider.capacity(),

                            rider.activeOrders(),

                            distance,

                            detour,

                            compatible
                    )
            );
        }

        return scoringService.rank(candidates);
    }


    public record OrderRoute(

            UUID orderId,

            RouteOptimizationService.Point pickup,

            RouteOptimizationService.Point destination

    ) {
    }


    public record RiderSnapshot(

            UUID riderId,

            boolean online,

            int capacity,

            int activeOrders,

            boolean existingOrderPickedUp,

            RouteOptimizationService.Point location,

            RouteOptimizationService.Point existingDestination

    ) {
    }
}