package Tomato_live.tracking;

import Tomato_live.common.GeoDistanceUtil;
import Tomato_live.order.Order;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;
import Tomato_live.restaurant.RestaurantProfileRepository;
import Tomato_live.rider.RiderLocationService.RiderLocation;
import Tomato_live.simulation.SimulationProperties;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class EtaService {

    private static final double AVERAGE_SPEED_KMPH = 20.0;
    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private static final long DISPATCH_BUFFER_SECONDS = 180;
    private static final long PICKUP_BUFFER_SECONDS = 120;
    private static final long DEFAULT_PREPARATION_SECONDS = 600;

    private static final double DEFAULT_SIMULATION_SPEED = 25.0;

    private static final double PICKUP_TARGET_SECONDS = 25.0;
    private static final double MIN_PICKUP_SECONDS = 5.0;
    private static final double MAX_PICKUP_SPEED_KMPH = 120.0;

    private final RestaurantProfileRepository restaurantRepository;
    private final JdbcTemplate jdbc;
    private final SimulationProperties simulationProperties;

    // ==========================================
    // CONSTRUCTORS
    // ==========================================

    public EtaService(
            RestaurantProfileRepository restaurantRepository
    ) {
        this(restaurantRepository, null, null);
    }

    @Autowired
    public EtaService(
            RestaurantProfileRepository restaurantRepository,
            JdbcTemplate jdbc,
            SimulationProperties simulationProperties
    ) {
        this.restaurantRepository = restaurantRepository;
        this.jdbc = jdbc;
        this.simulationProperties = simulationProperties;
    }

    // ==========================================
    // MAIN ETA CALCULATION
    // ==========================================

    public EtaEstimate calculate(
            Order order,
            Optional<RiderLocation> riderLocation,
            Instant now
    ) {

        if (order.getStatus() == OrderStatus.DELIVERED) {
            return deliveredEstimate(order);
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            return unknown("CANCELLED");
        }

        Optional<DemoDelivery> demoDelivery =
                findDemoDelivery(order);

        if (demoDelivery.isPresent()) {
            return calculateDemoEta(
                    order,
                    riderLocation,
                    now,
                    demoDelivery.get()
            );
        }

        return calculateNormalEta(
                order,
                riderLocation,
                now
        );
    }

    // ==========================================
    // FIND SIMULATED DELIVERY
    // ==========================================

    private Optional<DemoDelivery> findDemoDelivery(
            Order order
    ) {

        if (jdbc == null
                || simulationProperties == null
                || !order.isAutoManaged()) {

            return Optional.empty();
        }

        return jdbc.query(
                """
                SELECT
                    COALESCE(s.speed_kmh, 25.0) AS speed_kmh,
                    (dc.arrived_at IS NOT NULL) AS arrived

                FROM orders o

                JOIN users restaurant
                    ON restaurant.id = o.restaurant_id

                LEFT JOIN users rider
                    ON rider.id = o.rider_id

                LEFT JOIN simulated_riders s
                    ON s.rider_id = o.rider_id

                LEFT JOIN delivery_confirmations dc
                    ON dc.order_id = o.id
                    AND dc.rider_id = o.rider_id

                WHERE o.id = ?

                  AND o.auto_managed = TRUE

                  AND restaurant.role = 'RESTAURANT'

                  AND restaurant.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                  AND (
                      o.rider_id IS NULL
                      OR (
                          s.rider_id IS NOT NULL
                          AND rider.role = 'RIDER'
                          AND rider.email LIKE
                              'demo-rider-%@tomato.invalid'
                      )
                  )
                """,

                (rs, rowNum) -> new DemoDelivery(
                        rs.getDouble("speed_kmh"),
                        rs.getBoolean("arrived")
                ),

                order.getId()

        ).stream().findFirst();
    }

    // ==========================================
    // SIMULATION ETA
    // ==========================================

    private EtaEstimate calculateDemoEta(
            Order order,
            Optional<RiderLocation> riderLocation,
            Instant now,
            DemoDelivery demo
    ) {

        // Stop ETA when the rider reaches the customer.
        // The order remains PICKED_UP until OTP verification.

        if (demo.arrived()
                && order.getStatus() == OrderStatus.PICKED_UP) {

            return new EtaEstimate(
                    0L,
                    0,
                    0.0,
                    null,
                    "AWAITING_CONFIRMATION"
            );
        }

        double deliveryDistanceKm =
                GeoDistanceUtil.distanceInKm(
                        order.getPickupLat(),
                        order.getPickupLng(),
                        order.getDeliveryLat(),
                        order.getDeliveryLng()
                );

        double multiplier =
                validMultiplier(
                        simulationProperties.getSpeedMultiplier()
                );

        double speedKmh =
                validSpeed(demo.speedKmh());

        return switch (order.getStatus()) {

            case PLACED -> {

                if (order.getPaymentStatus()
                        != PaymentStatus.SUCCEEDED) {

                    yield unknown("PAYMENT_PENDING");
                }

                yield unknown("ESTIMATED_PREPARATION");
            }

            case ACCEPTED ->
                    unknown("ESTIMATED_PREPARATION");

            case READY -> {

                if (order.getRiderId() == null) {
                    yield unknown("WAITING_FOR_RIDER");
                }

                if (!hasOnlineLocation(riderLocation)) {
                    yield unknown("RIDER_LOCATION_UNAVAILABLE");
                }

                RiderLocation rider = riderLocation.get();

                Instant sampleTime =
                        locationTimestamp(rider, now);

                double pickupDistanceKm =
                        GeoDistanceUtil.distanceInKm(
                                rider.lat(),
                                rider.lng(),
                                order.getPickupLat(),
                                order.getPickupLng()
                        );

                double pickupSpeed =
                        resolvePickupSpeed(
                                speedKmh,
                                multiplier,
                                pickupDistanceKm,
                                order.getAssignedAt(),
                                sampleTime
                        );

                long pickupSeconds =
                        simulationTravelSeconds(
                                pickupDistanceKm,
                                pickupSpeed,
                                multiplier
                        );

                long deliverySeconds =
                        simulationTravelSeconds(
                                deliveryDistanceKm,
                                speedKmh,
                                multiplier
                        );

                yield liveEstimate(
                        pickupSeconds + deliverySeconds,
                        pickupDistanceKm + deliveryDistanceKm,
                        rider,
                        now,
                        "LIVE_PICKUP_ESTIMATE"
                );
            }

            case PICKED_UP -> {

                if (!hasOnlineLocation(riderLocation)) {
                    yield unknown("RIDER_LOCATION_UNAVAILABLE");
                }

                RiderLocation rider = riderLocation.get();

                // After pickup, only calculate the distance
                // between the rider and the customer.

                double remainingDistanceKm =
                        GeoDistanceUtil.distanceInKm(
                                rider.lat(),
                                rider.lng(),
                                order.getDeliveryLat(),
                                order.getDeliveryLng()
                        );

                long seconds =
                        simulationTravelSeconds(
                                remainingDistanceKm,
                                speedKmh,
                                multiplier
                        );

                yield liveEstimate(
                        seconds,
                        remainingDistanceKm,
                        rider,
                        now,
                        "LIVE_DELIVERY_ESTIMATE"
                );
            }

            case DELIVERED ->
                    deliveredEstimate(order);

            case CANCELLED ->
                    unknown("CANCELLED");
        };
    }

    // ==========================================
    // DYNAMIC PICKUP SPEED
    // ==========================================

    private double resolvePickupSpeed(
            double baseSpeed,
            double multiplier,
            double remainingDistanceKm,
            Instant assignedAt,
            Instant sampleTime
    ) {

        double safeBaseSpeed = validSpeed(baseSpeed);

        if (assignedAt == null
                || remainingDistanceKm <= 0.0) {

            return safeBaseSpeed;
        }

        double elapsedSeconds =
                Math.max(
                        0.0,
                        Duration.between(
                                assignedAt,
                                sampleTime
                        ).toMillis() / 1000.0
                );

        double remainingSeconds =
                Math.max(
                        MIN_PICKUP_SECONDS,
                        PICKUP_TARGET_SECONDS - elapsedSeconds
                );

        double requiredSpeed =
                remainingDistanceKm * 3600.0
                        / (remainingSeconds * multiplier);

        return Math.max(
                safeBaseSpeed,
                Math.min(
                        MAX_PICKUP_SPEED_KMPH,
                        requiredSpeed
                )
        );
    }

    // ==========================================
    // INDEPENDENT SIMULATION TRAVEL ESTIMATOR
    // ==========================================

    private long simulationTravelSeconds(
            double distanceKm,
            double speedKmh,
            double multiplier
    ) {

        if (!Double.isFinite(distanceKm)
                || distanceKm <= 0.0) {

            return 0L;
        }

        double effectiveSpeed =
                validSpeed(speedKmh)
                        * validMultiplier(multiplier);

        double seconds =
                distanceKm * 3600.0 / effectiveSpeed;

        return Math.max(
                1L,
                (long) Math.ceil(seconds)
        );
    }

    private double validSpeed(double speedKmh) {

        if (!Double.isFinite(speedKmh)
                || speedKmh <= 0.0) {

            return DEFAULT_SIMULATION_SPEED;
        }

        return speedKmh;
    }

    private double validMultiplier(double multiplier) {

        if (!Double.isFinite(multiplier)
                || multiplier <= 0.0) {

            return 1.0;
        }

        return multiplier;
    }

    // ==========================================
    // RIDER LOCATION VALIDATION
    // ==========================================

    private boolean hasOnlineLocation(
            Optional<RiderLocation> location
    ) {

        return location.isPresent()
                && location.get().online();
    }

    private Instant locationTimestamp(
            RiderLocation rider,
            Instant now
    ) {

        Instant sampleTime =
                rider.lastSeen() > 0
                        ? Instant.ofEpochMilli(
                                rider.lastSeen()
                        )
                        : now;

        return sampleTime.isAfter(now)
                ? now
                : sampleTime;
    }

    // ==========================================
    // LIVE ETA BASED ON GPS SAMPLE
    // ==========================================

    private EtaEstimate liveEstimate(
            long predictedSeconds,
            double distanceKm,
            RiderLocation rider,
            Instant now,
            String source
    ) {

        Instant sampleTime =
                locationTimestamp(rider, now);

        Instant predictedArrival =
                sampleTime.plusSeconds(
                        Math.max(0L, predictedSeconds)
                );

        long remainingSeconds =
                Math.max(
                        0L,
                        (long) Math.ceil(
                                Duration.between(
                                        now,
                                        predictedArrival
                                ).toMillis() / 1000.0
                        )
                );

        int remainingMinutes =
                (int) Math.ceil(
                        remainingSeconds / 60.0
                );

        return new EtaEstimate(
                remainingSeconds,
                remainingMinutes,
                roundDistance(distanceKm),
                predictedArrival,
                source
        );
    }

    // ==========================================
    // NORMAL DELIVERY ETA
    // CONTEST EVALUATION COMPATIBILITY
    // ==========================================

    private EtaEstimate calculateNormalEta(
            Order order,
            Optional<RiderLocation> riderLocation,
            Instant now
    ) {

        double restaurantToCustomer =
                roadDistance(
                        order.getPickupLat(),
                        order.getPickupLng(),
                        order.getDeliveryLat(),
                        order.getDeliveryLng()
                );

        return switch (order.getStatus()) {

            case PLACED -> {

                if (order.getPaymentStatus()
                        != PaymentStatus.SUCCEEDED) {

                    yield unknown("PAYMENT_PENDING");
                }

                yield estimate(
                        preparationSeconds(order)
                                + DISPATCH_BUFFER_SECONDS
                                + PICKUP_BUFFER_SECONDS
                                + travelSeconds(
                                        restaurantToCustomer
                                ),
                        restaurantToCustomer,
                        now,
                        "ESTIMATED_PREPARATION"
                );
            }

            case ACCEPTED -> {

                long remainingPreparation;

                if (order.getPreparationDueAt() != null) {

                    remainingPreparation =
                            Math.max(
                                    60L,
                                    Duration.between(
                                            now,
                                            order.getPreparationDueAt()
                                    ).getSeconds()
                            );

                } else {

                    remainingPreparation =
                            preparationSeconds(order);
                }

                yield estimate(
                        remainingPreparation
                                + DISPATCH_BUFFER_SECONDS
                                + PICKUP_BUFFER_SECONDS
                                + travelSeconds(
                                        restaurantToCustomer
                                ),
                        restaurantToCustomer,
                        now,
                        "ESTIMATED_PREPARATION"
                );
            }

            case READY -> {

                if (order.getRiderId() == null) {

                    yield estimate(
                            DISPATCH_BUFFER_SECONDS
                                    + PICKUP_BUFFER_SECONDS
                                    + travelSeconds(
                                            restaurantToCustomer
                                    ),
                            restaurantToCustomer,
                            now,
                            "WAITING_FOR_RIDER"
                    );
                }

                if (!hasOnlineLocation(riderLocation)) {

                    yield unknown("RIDER_LOCATION_UNAVAILABLE");
                }

                RiderLocation rider =
                        riderLocation.get();

                double riderToRestaurant =
                        roadDistance(
                                rider.lat(),
                                rider.lng(),
                                order.getPickupLat(),
                                order.getPickupLng()
                        );

                double remainingDistance =
                        riderToRestaurant
                                + restaurantToCustomer;

                yield estimate(
                        travelSeconds(remainingDistance)
                                + PICKUP_BUFFER_SECONDS,
                        remainingDistance,
                        now,
                        "LIVE_PICKUP_ESTIMATE"
                );
            }

            case PICKED_UP -> {

                if (!hasOnlineLocation(riderLocation)) {

                    yield unknown("RIDER_LOCATION_UNAVAILABLE");
                }

                RiderLocation rider =
                        riderLocation.get();

                double remainingDistance =
                        roadDistance(
                                rider.lat(),
                                rider.lng(),
                                order.getDeliveryLat(),
                                order.getDeliveryLng()
                        );

                yield estimate(
                        Math.max(
                                30L,
                                travelSeconds(remainingDistance)
                        ),
                        remainingDistance,
                        now,
                        "LIVE_DELIVERY_ESTIMATE"
                );
            }

            case DELIVERED ->
                    deliveredEstimate(order);

            case CANCELLED ->
                    unknown("CANCELLED");
        };
    }

    // ==========================================
    // RESTAURANT PREPARATION TIME
    // ==========================================

    private long preparationSeconds(Order order) {

        return restaurantRepository
                .findById(order.getRestaurantId())
                .map(
                        restaurant ->
                                (long) restaurant
                                        .getDefaultPrepSeconds()
                )
                .orElse(DEFAULT_PREPARATION_SECONDS);
    }

    // ==========================================
    // DISTANCE CALCULATION
    // ==========================================

    private double roadDistance(
            double lat1,
            double lng1,
            double lat2,
            double lng2
    ) {

        return GeoDistanceUtil.distanceInKm(
                lat1,
                lng1,
                lat2,
                lng2
        ) * ROAD_DISTANCE_FACTOR;
    }

    private long travelSeconds(double distanceKm) {

        return (long) Math.ceil(
                distanceKm / AVERAGE_SPEED_KMPH * 3600.0
        );
    }

    private double roundDistance(double distanceKm) {

        return Math.round(
                Math.max(0.0, distanceKm) * 1000.0
        ) / 1000.0;
    }

    // ==========================================
    // STANDARD ETA RESPONSE
    // ==========================================

    private EtaEstimate estimate(
            long seconds,
            double distanceKm,
            Instant now,
            String source
    ) {

        long safeSeconds =
                Math.max(0L, seconds);

        int minutes =
                (int) Math.ceil(safeSeconds / 60.0);

        double roundedDistance =
                Math.round(
                        distanceKm * 100.0
                ) / 100.0;

        return new EtaEstimate(
                safeSeconds,
                minutes,
                roundedDistance,
                now.plusSeconds(safeSeconds),
                source
        );
    }

    // ==========================================
    // DELIVERED RESPONSE
    // ==========================================

    private EtaEstimate deliveredEstimate(Order order) {

        return new EtaEstimate(
                0L,
                0,
                0.0,
                order.getDeliveredAt(),
                "DELIVERED"
        );
    }

    // ==========================================
    // UNKNOWN ETA RESPONSE
    // ==========================================

    private EtaEstimate unknown(String reason) {

        return new EtaEstimate(
                null,
                null,
                null,
                null,
                reason
        );
    }

    // ==========================================
    // INTERNAL SIMULATION DATA
    // ==========================================

    private record DemoDelivery(
            double speedKmh,
            boolean arrived
    ) {}

    // ==========================================
    // PUBLIC ETA RESPONSE CONTRACT
    // ==========================================

    public record EtaEstimate(
            Long seconds,
            Integer minutes,
            Double distanceKm,
            Instant estimatedDeliveryAt,
            String source
    ) {}
}