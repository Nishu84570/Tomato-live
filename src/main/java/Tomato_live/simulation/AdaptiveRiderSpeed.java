package Tomato_live.simulation;

import java.time.Duration;
import java.time.Instant;

public final class AdaptiveRiderSpeed {

    private static final double MIN_SPEED = 8.0;

    private static final double NORMAL_SPEED = 28.0;

    private static final double MAX_CRUISE_SPEED = 55.0;

    private static final double MAX_INITIAL_PICKUP_SPEED = 90.0;

    private static final double BRAKING_DISTANCE_KM = 0.20;

    private static final double INITIAL_PICKUP_TARGET_SECONDS = 25.0;

    private AdaptiveRiderSpeed() {
    }

    // ==========================================
    // ADAPTIVE SPEED FOR EACH RESTAURANT LEG
    // ==========================================

    public static double pickupSpeed(
            double distanceKm,
            double baseSpeedKmh,
            double multiplier,
            boolean initialPickup,
            Instant assignedAt,
            Instant now
    ) {

        double distance =
                safeDistance(distanceKm);

        double safeMultiplier =
                safeMultiplier(multiplier);

        double cruiseSpeed =
                calculateCruiseSpeed(
                        distance,
                        baseSpeedKmh
                );

        /*
         * Initial restaurant pickup receives higher priority.
         * Intermediate pickups receive their own adaptive speed
         * instead of using the original assignment timestamp.
         */

        if (initialPickup
                && assignedAt != null
                && now != null
                && distance > BRAKING_DISTANCE_KM) {

            double elapsed =
                    Math.max(
                            0.0,
                            Duration.between(
                                    assignedAt,
                                    now
                            ).toMillis() / 1000.0
                    );

            double remainingTime =
                    Math.max(
                            5.0,
                            INITIAL_PICKUP_TARGET_SECONDS
                                    - elapsed
                    );

            double requiredSpeed =
                    distance * 3600.0
                            / remainingTime;

            cruiseSpeed =
                    Math.min(
                            MAX_INITIAL_PICKUP_SPEED,
                            Math.max(
                                    cruiseSpeed,
                                    requiredSpeed
                            )
                    );
        }

        double effectiveSpeed =
                applyDeceleration(
                        distance,
                        cruiseSpeed
                );

        /*
         * MovementService already applies speedMultiplier.
         * Divide here to avoid multiplying simulation speed twice.
         */

        return effectiveSpeed / safeMultiplier;
    }

    // ==========================================
    // ADAPTIVE CUSTOMER DELIVERY SPEED
    // ==========================================

    public static double deliverySpeed(
            double distanceKm,
            double baseSpeedKmh,
            double multiplier
    ) {

        double distance =
                safeDistance(distanceKm);

        double cruiseSpeed =
                calculateCruiseSpeed(
                        distance,
                        baseSpeedKmh
                );

        return applyDeceleration(
                distance,
                cruiseSpeed
        ) / safeMultiplier(multiplier);
    }

    // ==========================================
    // DISTANCE-BASED CRUISE SPEED
    // ==========================================

    private static double calculateCruiseSpeed(
            double distanceKm,
            double baseSpeedKmh
    ) {

        double baseSpeed =
                Double.isFinite(baseSpeedKmh)
                        && baseSpeedKmh > 0
                        ? baseSpeedKmh
                        : NORMAL_SPEED;

        double adaptiveSpeed =
                NORMAL_SPEED
                        + 27.0 * Math.min(
                                1.0,
                                Math.sqrt(distanceKm)
                        );

        return Math.min(
                MAX_CRUISE_SPEED,
                Math.max(
                        baseSpeed,
                        adaptiveSpeed
                )
        );
    }

    // ==========================================
    // SMOOTH NON-LINEAR DECELERATION
    // ==========================================

    private static double applyDeceleration(
            double distanceKm,
            double cruiseSpeed
    ) {

        if (distanceKm >= BRAKING_DISTANCE_KM) {

            return cruiseSpeed;
        }

        double progress =
                Math.max(
                        0.0,
                        Math.min(
                                1.0,
                                distanceKm
                                        / BRAKING_DISTANCE_KM
                        )
                );

        // Smoothstep interpolation.

        double gradient =
                progress * progress
                        * (3.0 - 2.0 * progress);

        return MIN_SPEED
                + (cruiseSpeed - MIN_SPEED)
                * gradient;
    }

    private static double safeDistance(double distance) {

        return Double.isFinite(distance)
                ? Math.max(0.0, distance)
                : 0.0;
    }

    private static double safeMultiplier(double multiplier) {

        return Double.isFinite(multiplier)
                && multiplier > 0.0
                ? multiplier
                : 1.0;
    }
}