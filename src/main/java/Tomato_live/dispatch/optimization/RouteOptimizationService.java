package Tomato_live.dispatch.optimization;

import org.springframework.stereotype.Service;

@Service
public class RouteOptimizationService {

    private static final double EARTH_RADIUS_KM = 6371.0088;

    private static final double AVERAGE_SPEED_KMH = 25.0;

    private static final double ROAD_DISTANCE_FACTOR = 1.30;


    // Calculate geographical distance using Haversine formula.

    public double distanceKm(
            double lat1,
            double lng1,
            double lat2,
            double lng2
    ) {

        validateCoordinates(lat1, lng1);
        validateCoordinates(lat2, lng2);

        double deltaLat = Math.toRadians(lat2 - lat1);

        double deltaLng = Math.toRadians(lng2 - lng1);

        double a =

                Math.pow(Math.sin(deltaLat / 2), 2)

                + Math.cos(Math.toRadians(lat1))

                * Math.cos(Math.toRadians(lat2))

                * Math.pow(Math.sin(deltaLng / 2), 2);

        a = Math.max(0, Math.min(1, a));

        double c = 2 * Math.atan2(
                Math.sqrt(a),
                Math.sqrt(1 - a)
        );

        return EARTH_RADIUS_KM * c;
    }


    // Approximate actual road distance.

    public double roadDistanceKm(
            Point from,
            Point to
    ) {

        return distanceKm(
                from.lat(),
                from.lng(),
                to.lat(),
                to.lng()
        ) * ROAD_DISTANCE_FACTOR;
    }


    // Estimate travel duration.

    public long travelSeconds(double distanceKm) {

        if (!Double.isFinite(distanceKm)
                || distanceKm < 0) {

            throw new IllegalArgumentException(
                    "Invalid travel distance"
            );
        }

        return (long) Math.ceil(
                distanceKm / AVERAGE_SPEED_KMH * 3600
        );
    }


    // Evaluate batching with an already picked-up order.
    // Existing order is delivered first.

    public RouteEvaluation evaluateBatch(
            Point rider,
            Point existingDestination,
            Point newPickup,
            Point newDestination
    ) {

        double originalRoute = roadDistanceKm(
                rider,
                existingDestination
        );

        double riderToPickup = roadDistanceKm(
                rider,
                newPickup
        );

        double pickupToExisting = roadDistanceKm(
                newPickup,
                existingDestination
        );

        double existingToNew = roadDistanceKm(
                existingDestination,
                newDestination
        );

        double existingDeliveryRoute =

                riderToPickup + pickupToExisting;

        double combinedRoute =

                existingDeliveryRoute + existingToNew;

        double additionalDistance = Math.max(
                0,
                combinedRoute - originalRoute
        );

        double existingOrderDetour = Math.max(
                0,
                existingDeliveryRoute - originalRoute
        );

        return new RouteEvaluation(

                originalRoute,

                combinedRoute,

                additionalDistance,

                existingOrderDetour,

                travelSeconds(existingOrderDetour) + 60,

                travelSeconds(combinedRoute) + 60
        );
    }


    private void validateCoordinates(
            double lat,
            double lng
    ) {

        if (!Double.isFinite(lat)
                || !Double.isFinite(lng)
                || Math.abs(lat) > 90
                || Math.abs(lng) > 180) {

            throw new IllegalArgumentException(
                    "Invalid geographical coordinates"
            );
        }
    }


    public record Point(
            double lat,
            double lng
    ) {
    }


    public record RouteEvaluation(

            double originalDistanceKm,

            double combinedDistanceKm,

            double additionalDistanceKm,

            double existingOrderDetourKm,

            long existingOrderDelaySeconds,

            long combinedTravelSeconds

    ) {
    }
}