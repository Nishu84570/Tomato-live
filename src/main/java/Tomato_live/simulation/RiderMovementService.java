package Tomato_live.simulation;

import Tomato_live.dispatch.optimization
        .RouteOptimizationService;

import org.springframework.stereotype.Service;


@Service
public class RiderMovementService {

    private static final double EARTH_RADIUS_KM =
            6371.0088;


    private final RouteOptimizationService routeService;


    public RiderMovementService(

            RouteOptimizationService routeService

    ) {

        this.routeService = routeService;
    }


    // =====================================================
    // CALCULATE NEXT RIDER POSITION
    // =====================================================

    public MovementResult moveTowards(

            double currentLat,

            double currentLng,

            double targetLat,

            double targetLng,

            double speedKmh,

            double elapsedSeconds,

            double speedMultiplier,

            double arrivalToleranceMeters

    ) {

        if (!Double.isFinite(speedKmh)

                || !Double.isFinite(elapsedSeconds)

                || !Double.isFinite(speedMultiplier)

                || !Double.isFinite(arrivalToleranceMeters)

                || speedKmh <= 0

                || elapsedSeconds < 0

                || speedMultiplier <= 0

                || arrivalToleranceMeters < 0) {

            throw new IllegalArgumentException(

                    "Invalid movement configuration"
            );
        }


        double remainingDistanceKm =

                routeService.distanceKm(

                        currentLat,

                        currentLng,

                        targetLat,

                        targetLng
                );


        double maximumTravelKm =

                speedKmh

                        * elapsedSeconds

                        * speedMultiplier

                        / 3600.0;


        double toleranceKm =

                arrivalToleranceMeters / 1000.0;


        // Already at destination.

        if (remainingDistanceKm <= toleranceKm) {

            return new MovementResult(

                    targetLat,

                    targetLng,

                    true,

                    0
            );
        }


        // Destination reachable in current tick.

        if (maximumTravelKm >= remainingDistanceKm) {

            return new MovementResult(

                    targetLat,

                    targetLng,

                    true,

                    0
            );
        }


        double bearing = calculateBearing(

                currentLat,

                currentLng,

                targetLat,

                targetLng
        );


        double angularDistance =

                maximumTravelKm / EARTH_RADIUS_KM;


        double lat1 = Math.toRadians(currentLat);

        double lng1 = Math.toRadians(currentLng);


        double lat2 = Math.asin(

                Math.sin(lat1)

                        * Math.cos(angularDistance)

                        + Math.cos(lat1)

                        * Math.sin(angularDistance)

                        * Math.cos(bearing)
        );


        double lng2 = lng1 + Math.atan2(

                Math.sin(bearing)

                        * Math.sin(angularDistance)

                        * Math.cos(lat1),

                Math.cos(angularDistance)

                        - Math.sin(lat1)

                        * Math.sin(lat2)
        );


        double nextLat = Math.toDegrees(lat2);


        double nextLng = normalizeLongitude(

                Math.toDegrees(lng2)
        );


        double newRemainingDistance =

                routeService.distanceKm(

                        nextLat,

                        nextLng,

                        targetLat,

                        targetLng
                );


        boolean arrived =

                newRemainingDistance <= toleranceKm;


        return new MovementResult(

                arrived ? targetLat : nextLat,

                arrived ? targetLng : nextLng,

                arrived,

                arrived ? 0 : newRemainingDistance
        );
    }


    // =====================================================
    // CALCULATE MOVEMENT DIRECTION
    // =====================================================

    private double calculateBearing(

            double fromLat,

            double fromLng,

            double toLat,

            double toLng

    ) {

        double lat1 = Math.toRadians(fromLat);

        double lat2 = Math.toRadians(toLat);


        double deltaLng = Math.toRadians(

                toLng - fromLng
        );


        double y =

                Math.sin(deltaLng)

                        * Math.cos(lat2);


        double x =

                Math.cos(lat1)

                        * Math.sin(lat2)

                        - Math.sin(lat1)

                        * Math.cos(lat2)

                        * Math.cos(deltaLng);


        return Math.atan2(y, x);
    }


    private double normalizeLongitude(
            double longitude
    ) {

        return ((longitude + 540) % 360) - 180;
    }


    // =====================================================
    // MOVEMENT RESULT
    // =====================================================

    public record MovementResult(

            double lat,

            double lng,

            boolean arrived,

            double remainingDistanceKm

    ) {
    }
}