package Tomato_live.tracking;

import Tomato_live.order.OrderPickupRouteService;
import Tomato_live.restaurant.MultiRestaurantPlanner;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class PickupRouteMetrics {

    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private static final double DEFAULT_SPEED_KMH = 22.0;

    private static final double MIN_SPEED_KMH = 8.0;

    private static final double MAX_SPEED_KMH = 45.0;

    private static final int PICKUP_HANDOVER_SECONDS = 10;


    // ==========================================
    // CALCULATE LIVE PICKUP ROUTE METRICS
    // ==========================================

    public Metrics calculate(

            List<OrderPickupRouteService.PickupStop>
                    route,

            Double riderLat,

            Double riderLng,

            Double riderSpeedKmh,

            double deliveryLat,

            double deliveryLng,

            boolean arrivedAtDestination,

            boolean delivered

    ) {

        List<OrderPickupRouteService.PickupStop>
                orderedStops =

                route == null

                        ? List.of()

                        : route.stream()

                                .sorted(

                                        Comparator.comparingInt(

                                                OrderPickupRouteService
                                                        .PickupStop
                                                        ::stopNo
                                        )
                                )

                                .toList();

        int totalPickups =
                orderedStops.size();

        int completedPickups =

                (int) orderedStops.stream()

                        .filter(

                                OrderPickupRouteService
                                        .PickupStop
                                        ::collected
                        )

                        .count();


        // ======================================
        // DELIVERY ARRIVED OR COMPLETED
        // ======================================

        if (arrivedAtDestination || delivered) {

            return new Metrics(

                    null,

                    null,

                    deliveryLat,

                    deliveryLng,

                    totalPickups,

                    completedPickups,

                    0.0,

                    0L,

                    delivered

                            ? "DELIVERED"

                            : "AWAITING_CONFIRMATION"
            );
        }


        // ======================================
        // FIND REMAINING PICKUPS
        // ======================================

        List<OrderPickupRouteService.PickupStop>
                pendingStops =

                orderedStops.stream()

                        .filter(

                                stop ->
                                        !stop.collected()
                        )

                        .toList();

        OrderPickupRouteService.PickupStop nextStop =

                pendingStops.isEmpty()

                        ? null

                        : pendingStops.getFirst();

        Double nextTargetLat =

                nextStop == null

                        ? deliveryLat

                        : nextStop.pickupLat();

        Double nextTargetLng =

                nextStop == null

                        ? deliveryLng

                        : nextStop.pickupLng();

        String currentRestaurant =

                nextStop == null

                        ? null

                        : nextStop.restaurantName();

        Integer currentStopNumber =

                nextStop == null

                        ? null

                        : nextStop.stopNo();


        // ======================================
        // NO LIVE RIDER LOCATION
        // ======================================

        if (!validLocation(

                riderLat,

                riderLng

        )) {

            return new Metrics(

                    currentRestaurant,

                    currentStopNumber,

                    nextTargetLat,

                    nextTargetLng,

                    totalPickups,

                    completedPickups,

                    null,

                    null,

                    "WAITING_FOR_RIDER_LOCATION"
            );
        }


        // ======================================
        // CALCULATE ALL REMAINING ROUTE LEGS
        // ======================================

        double currentLat = riderLat;

        double currentLng = riderLng;

        double remainingDistanceKm = 0;

        double estimatedSeconds = 0;

        double currentSpeed =

                resolveSpeed(riderSpeedKmh);

        boolean firstLeg = true;


        // ======================================
        // RIDER -> RESTAURANTS
        // ======================================

        for (var stop : pendingStops) {

            double legDistance = roadDistanceKm(

                    currentLat,

                    currentLng,

                    stop.pickupLat(),

                    stop.pickupLng()
            );

            remainingDistanceKm +=
                    legDistance;

            double speed =

                    firstLeg

                            ? currentSpeed

                            : DEFAULT_SPEED_KMH;

            estimatedSeconds +=

                    travelSeconds(

                            legDistance,

                            speed
                    );

            estimatedSeconds +=
                    PICKUP_HANDOVER_SECONDS;

            currentLat =
                    stop.pickupLat();

            currentLng =
                    stop.pickupLng();

            firstLeg = false;
        }


        // ======================================
        // FINAL RESTAURANT -> CUSTOMER
        // ======================================

        double destinationDistance =

                roadDistanceKm(

                        currentLat,

                        currentLng,

                        deliveryLat,

                        deliveryLng
                );

        remainingDistanceKm +=
                destinationDistance;

        double destinationSpeed =

                firstLeg

                        ? currentSpeed

                        : DEFAULT_SPEED_KMH;

        estimatedSeconds +=

                travelSeconds(

                        destinationDistance,

                        destinationSpeed
                );


        // ======================================
        // BUILD LIVE TRACKING RESPONSE
        // ======================================

        return new Metrics(

                currentRestaurant,

                currentStopNumber,

                nextTargetLat,

                nextTargetLng,

                totalPickups,

                completedPickups,

                Math.round(

                        remainingDistanceKm * 100.0

                ) / 100.0,

                Math.max(

                        1L,

                        (long) Math.ceil(
                                estimatedSeconds
                        )
                ),

                nextStop == null

                        ? "MOVING_TO_CUSTOMER"

                        : "MOVING_TO_RESTAURANT"
        );
    }


    // ==========================================
    // ROAD DISTANCE ESTIMATION
    // ==========================================

    private double roadDistanceKm(

            double startLat,

            double startLng,

            double endLat,

            double endLng

    ) {

        return MultiRestaurantPlanner.distanceKm(

                startLat,

                startLng,

                endLat,

                endLng

        ) * ROAD_DISTANCE_FACTOR;
    }


    // ==========================================
    // SPEED VALIDATION
    // ==========================================

    private double resolveSpeed(

            Double speedKmh

    ) {

        if (speedKmh == null

                || !Double.isFinite(speedKmh)

                || speedKmh <= 0) {

            return DEFAULT_SPEED_KMH;
        }

        return Math.max(

                MIN_SPEED_KMH,

                Math.min(

                        MAX_SPEED_KMH,

                        speedKmh
                )
        );
    }


    // ==========================================
    // TRAVEL TIME
    // ==========================================

    private double travelSeconds(

            double distanceKm,

            double speedKmh

    ) {

        if (distanceKm <= 0) {

            return 0;
        }

        return distanceKm

                / speedKmh

                * 3600;
    }


    // ==========================================
    // COORDINATE VALIDATION
    // ==========================================

    private boolean validLocation(

            Double lat,

            Double lng

    ) {

        return lat != null

                && lng != null

                && Double.isFinite(lat)

                && Double.isFinite(lng)

                && Math.abs(lat) <= 90

                && Math.abs(lng) <= 180;
    }


    // ==========================================
    // LIVE ROUTE METRICS RESPONSE
    // ==========================================

    public record Metrics(

            String currentRestaurantName,

            Integer currentStopNumber,

            Double targetLat,

            Double targetLng,

            int totalPickups,

            int completedPickups,

            Double remainingDistanceKm,

            Long estimatedRemainingSeconds,

            String deliveryPhase

    ) {}
}