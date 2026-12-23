package Tomato_live.dispatch.optimization;

import org.springframework.stereotype.Service;

@Service
public class BatchingPolicyService {

    private static final int MAX_BATCH_SIZE = 2;

    private static final double MAX_PICKUP_DISTANCE_KM = 2.0;

    private static final double MAX_DESTINATION_DISTANCE_KM = 3.0;

    private static final double MAX_ADDITIONAL_DISTANCE_KM = 4.0;

    private static final long MAX_EXISTING_DELAY_SECONDS = 300;

    private final RouteOptimizationService routeService;


    public BatchingPolicyService(
            RouteOptimizationService routeService
    ) {

        this.routeService = routeService;
    }


    public BatchDecision evaluate(
            BatchRequest request
    ) {

        if (request.capacity() < 1
                || request.activeOrders() < 0) {

            return rejected("INVALID_CAPACITY");
        }

        if (request.activeOrders()
                >= request.capacity()) {

            return rejected("CAPACITY_FULL");
        }

        if (request.activeOrders()
                >= MAX_BATCH_SIZE) {

            return rejected("BATCH_LIMIT_REACHED");
        }

        // A free rider does not require batching.

        if (request.activeOrders() == 0) {

            return new BatchDecision(
                    true,
                    "FREE_RIDER",
                    0,
                    0
            );
        }

        // Only batch with an already picked-up order.

        if (!request.existingOrderPickedUp()) {

            return rejected(
                    "EXISTING_ORDER_NOT_PICKED_UP"
            );
        }

        if (request.riderLocation() == null
                || request.existingDestination() == null
                || request.newPickup() == null
                || request.newDestination() == null) {

            return rejected("LOCATION_UNAVAILABLE");
        }

        double pickupDistance =

                routeService.roadDistanceKm(

                        request.riderLocation(),

                        request.newPickup()
                );

        if (pickupDistance
                > MAX_PICKUP_DISTANCE_KM) {

            return rejected("PICKUP_TOO_FAR");
        }

        double destinationDistance =

                routeService.roadDistanceKm(

                        request.existingDestination(),

                        request.newDestination()
                );

        if (destinationDistance
                > MAX_DESTINATION_DISTANCE_KM) {

            return rejected(
                    "DESTINATIONS_NOT_COMPATIBLE"
            );
        }

        var route = routeService.evaluateBatch(

                request.riderLocation(),

                request.existingDestination(),

                request.newPickup(),

                request.newDestination()
        );

        if (route.additionalDistanceKm()
                > MAX_ADDITIONAL_DISTANCE_KM) {

            return rejected("EXCESSIVE_EXTRA_DISTANCE");
        }

        if (route.existingOrderDelaySeconds()
                > MAX_EXISTING_DELAY_SECONDS) {

            return rejected("EXISTING_ORDER_DELAY");
        }

        return new BatchDecision(

                true,

                "COMPATIBLE_ROUTE",

                route.existingOrderDetourKm(),

                route.existingOrderDelaySeconds()
        );
    }


    private BatchDecision rejected(
            String reason
    ) {

        return new BatchDecision(

                false,

                reason,

                0,

                0
        );
    }


    public record BatchRequest(

            int capacity,

            int activeOrders,

            boolean existingOrderPickedUp,

            RouteOptimizationService.Point riderLocation,

            RouteOptimizationService.Point existingDestination,

            RouteOptimizationService.Point newPickup,

            RouteOptimizationService.Point newDestination

    ) {
    }


    public record BatchDecision(

            boolean allowed,

            String reason,

            double detourKm,

            long estimatedDelaySeconds

    ) {
    }
}