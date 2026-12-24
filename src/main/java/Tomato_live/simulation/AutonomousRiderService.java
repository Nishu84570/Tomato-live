package Tomato_live.simulation;

import Tomato_live.common.GeoDistanceUtil;
import Tomato_live.simulation.SimulatedRiderRepository.SimulatedRider;
import Tomato_live.simulation.SimulatedRiderRepository.SimulationState;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.Optional;
import java.util.UUID;

@Service
public class AutonomousRiderService {

    // =====================================================
    // PICKUP CONFIGURATION
    // =====================================================

    private static final double PICKUP_TARGET_SECONDS = 25.0;

    private static final double PICKUP_ARRIVAL_TOLERANCE = 0.25;

    // =====================================================
    // DELIVERY SPEED CONFIGURATION
    // =====================================================

    private static final double MIN_CRUISE_SPEED = 12.0;

    private static final double MAX_CRUISE_SPEED = 42.0;

    private static final double INITIAL_SPEED = 3.0;

    private static final double MIN_APPROACH_SPEED = 0.8;

    private static final double ACCELERATION_KMH_PER_SECOND = 2.4;

    private static final double BRAKING_ACCELERATION = 0.12;

    private static final double FULL_ACCELERATION_SECONDS =
            (MAX_CRUISE_SPEED - INITIAL_SPEED)
                    / ACCELERATION_KMH_PER_SECOND;

    private final SimulatedRiderRepository repository;

    private final RiderMovementService movementService;

    private final SimulationProperties properties;

    private final ObjectProvider<SimulationGateway> gatewayProvider;

    private final JdbcTemplate jdbc;

    // =====================================================
    // CONSTRUCTORS
    // =====================================================

    public AutonomousRiderService(
            SimulatedRiderRepository repository,
            RiderMovementService movementService,
            SimulationProperties properties,
            ObjectProvider<SimulationGateway> gatewayProvider
    ) {
        this(
                repository,
                movementService,
                properties,
                gatewayProvider,
                null
        );
    }

    @Autowired
    public AutonomousRiderService(
            SimulatedRiderRepository repository,
            RiderMovementService movementService,
            SimulationProperties properties,
            ObjectProvider<SimulationGateway> gatewayProvider,
            JdbcTemplate jdbc
    ) {
        this.repository = repository;
        this.movementService = movementService;
        this.properties = properties;
        this.gatewayProvider = gatewayProvider;
        this.jdbc = jdbc;
    }

    // =====================================================
    // CHECK INTEGRATION
    // =====================================================

    public boolean isIntegrationReady() {

        return gatewayProvider.getIfAvailable() != null;
    }

    // =====================================================
    // PROCESS RIDER TICK
    // =====================================================

    @Transactional
    public void processTick(UUID riderId) {

        if (!properties.isEnabled()) {
            return;
        }

        SimulationGateway gateway =
                gatewayProvider.getIfAvailable();

        if (gateway == null) {
            return;
        }

        Optional<SimulatedRider> optionalRider =
                repository.findForUpdate(riderId);

        if (optionalRider.isEmpty()) {
            return;
        }

        SimulatedRider rider = optionalRider.get();

        Instant now = Instant.now();

        if (rider.lastTickAt() != null
                && Duration.between(
                        rider.lastTickAt(),
                        now
                ).toMillis() < properties.getTickMillis()) {

            return;
        }

        double elapsedSeconds =
                calculateElapsedSeconds(
                        rider.lastTickAt(),
                        now
                );

        // Give priority to deliveries waiting for OTP.

        Optional<DeliveryTask> waitingDelivery =
                findWaitingDelivery(rider.riderId());

        if (waitingDelivery.isPresent()) {

            holdAtDestination(
                    rider,
                    waitingDelivery.get(),
                    gateway
            );

            return;
        }

        gateway.publishLocation(
                rider.riderId(),
                rider.lat(),
                rider.lng()
        );

        Optional<DeliveryTask> task =
                gateway.findAssignedDemoOrder(
                        rider.riderId()
                );

        if (task.isEmpty()) {

            processIdleRider(
                    rider,
                    gateway,
                    now
            );

            return;
        }

        DeliveryTask delivery = task.get();

        switch (delivery.status()) {

            case READY -> moveToPickup(
                    rider,
                    delivery,
                    gateway,
                    elapsedSeconds
            );

            case PICKED_UP -> moveToCustomer(
                    rider,
                    delivery,
                    gateway,
                    elapsedSeconds
            );

            case AWAITING_CONFIRMATION -> holdAtDestination(
                    rider,
                    delivery,
                    gateway
            );

            case TERMINAL -> markIdle(rider);
        }
    }

    // =====================================================
    // PROCESS IDLE RIDER
    // =====================================================

    private void processIdleRider(
            SimulatedRider rider,
            SimulationGateway gateway,
            Instant now
    ) {

        Optional<PendingOffer> optionalOffer =
                gateway.findPendingDemoOffer(
                        rider.riderId()
                );

        if (optionalOffer.isEmpty()) {

            markIdle(rider);

            return;
        }

        PendingOffer offer = optionalOffer.get();

        if (!now.isBefore(offer.expiresAt())) {

            markIdle(rider);

            return;
        }

        Instant acceptanceTime =
                offer.createdAt().plusSeconds(
                        properties.getOfferAcceptanceDelaySeconds()
                );

        if (now.isBefore(acceptanceTime)) {

            markIdle(rider);

            return;
        }

        // Existing offer service ensures atomic assignment,
        // capacity checks and offer expiry validation.

        gateway.acceptOffer(
                rider.riderId(),
                offer.offerId()
        );

        Optional<DeliveryTask> acceptedOrder =
                gateway.findAssignedDemoOrder(
                        rider.riderId()
                );

        if (acceptedOrder.isEmpty()) {

            markIdle(rider);

            return;
        }

        DeliveryTask task = acceptedOrder.get();

        if (task.status() == DeliveryStatus.TERMINAL) {

            markIdle(rider);

            return;
        }

        if (task.status()
                == DeliveryStatus.AWAITING_CONFIRMATION) {

            holdAtDestination(
                    rider,
                    task,
                    gateway
            );

            return;
        }

        SimulationState state =
                task.status() == DeliveryStatus.PICKED_UP
                        ? SimulationState.MOVING_TO_CUSTOMER
                        : SimulationState.MOVING_TO_PICKUP;

        repository.update(
                rider.riderId(),
                rider.lat(),
                rider.lng(),
                state,
                task.orderId()
        );
    }

    // =====================================================
    // FAST RESTAURANT PICKUP
    // =====================================================

    private void moveToPickup(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway,
            double elapsedSeconds
    ) {

        RiderMovementService.MovementResult movement;

        if (jdbc == null) {

            // Preserve the original standalone
            // simulation constructor behaviour.

            movement = movementService.moveTowards(
                    rider.lat(),
                    rider.lng(),
                    task.pickupLat(),
                    task.pickupLng(),
                    rider.speedKmh(),
                    elapsedSeconds,
                    properties.getSpeedMultiplier(),
                    properties.getArrivalToleranceMeters()
            );

        } else {

            double remainingKm =
                    GeoDistanceUtil.distanceInKm(
                            rider.lat(),
                            rider.lng(),
                            task.pickupLat(),
                            task.pickupLng()
                    );

            double phaseAgeSeconds =
                    getPhaseAgeSeconds(
                            task.orderId(),
                            DeliveryStatus.READY
                    );

            double tickSeconds =
                    Math.max(
                            0.01,
                            elapsedSeconds
                    );

            double ageBeforeTick =
                    Math.max(
                            0.0,
                            phaseAgeSeconds - tickSeconds
                    );

            double remainingPickupSeconds =
                    Math.max(
                            tickSeconds,
                            PICKUP_TARGET_SECONDS - ageBeforeTick
                    );

            // Calculate virtual movement speed based on
            // the remaining distance and pickup deadline.

            double requiredSpeedKmh =
                    (remainingKm * 3600.0)
                            / remainingPickupSeconds;

            double pickupSpeedKmh =
                    Math.max(
                            1.0,
                            Math.nextUp(requiredSpeedKmh)
                    );

            movement = movementService.moveTowards(
                    rider.lat(),
                    rider.lng(),
                    task.pickupLat(),
                    task.pickupLng(),
                    pickupSpeedKmh,
                    tickSeconds,
                    1.0,
                    PICKUP_ARRIVAL_TOLERANCE
            );
        }

        gateway.publishLocation(
                rider.riderId(),
                movement.lat(),
                movement.lng()
        );

        if (movement.arrived()) {

            repository.update(
                    rider.riderId(),
                    task.pickupLat(),
                    task.pickupLng(),
                    SimulationState.MOVING_TO_CUSTOMER,
                    task.orderId()
            );

            gateway.markPickedUp(
                    rider.riderId(),
                    task.orderId()
            );

            return;
        }

        repository.update(
                rider.riderId(),
                movement.lat(),
                movement.lng(),
                SimulationState.MOVING_TO_PICKUP,
                task.orderId()
        );
    }

    // =====================================================
    // CUSTOMER DELIVERY MOVEMENT
    // =====================================================

    private void moveToCustomer(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway,
            double elapsedSeconds
    ) {

        RiderMovementService.MovementResult movement;

        if (jdbc == null) {

            movement = movementService.moveTowards(
                    rider.lat(),
                    rider.lng(),
                    task.deliveryLat(),
                    task.deliveryLng(),
                    rider.speedKmh(),
                    elapsedSeconds,
                    properties.getSpeedMultiplier(),
                    properties.getArrivalToleranceMeters()
            );

        } else {

            double remainingKm =
                    GeoDistanceUtil.distanceInKm(
                            rider.lat(),
                            rider.lng(),
                            task.deliveryLat(),
                            task.deliveryLng()
                    );

            double routeDistanceKm =
                    GeoDistanceUtil.distanceInKm(
                            task.pickupLat(),
                            task.pickupLng(),
                            task.deliveryLat(),
                            task.deliveryLng()
                    );

            double phaseAgeSeconds =
                    getPhaseAgeSeconds(
                            task.orderId(),
                            DeliveryStatus.PICKED_UP
                    );

            double adaptiveSpeed =
                    calculateAdaptiveSpeed(
                            rider.speedKmh(),
                            properties.getSpeedMultiplier(),
                            remainingKm,
                            routeDistanceKm,
                            phaseAgeSeconds
                    );

            movement = movementService.moveTowards(
                    rider.lat(),
                    rider.lng(),
                    task.deliveryLat(),
                    task.deliveryLng(),
                    adaptiveSpeed,
                    elapsedSeconds,
                    1.0,
                    arrivalToleranceMeters()
            );
        }

        gateway.publishLocation(
                rider.riderId(),
                movement.lat(),
                movement.lng()
        );

        if (movement.arrived()) {

            if (jdbc == null) {

                gateway.markDelivered(
                        rider.riderId(),
                        task.orderId()
                );

                repository.update(
                        rider.riderId(),
                        task.deliveryLat(),
                        task.deliveryLng(),
                        SimulationState.IDLE,
                        null
                );

                return;
            }

            // Keep the rider at the exact destination.

            repository.update(
                    rider.riderId(),
                    task.deliveryLat(),
                    task.deliveryLng(),
                    SimulationState.MOVING_TO_CUSTOMER,
                    task.orderId()
            );

            // SimulationGatewayImpl creates the OTP
            // confirmation instead of completing the order.

            gateway.markDelivered(
                    rider.riderId(),
                    task.orderId()
            );

            return;
        }

        repository.update(
                rider.riderId(),
                movement.lat(),
                movement.lng(),
                SimulationState.MOVING_TO_CUSTOMER,
                task.orderId()
        );
    }

    // =====================================================
    // ADAPTIVE DELIVERY SPEED
    // =====================================================

    private static double calculateAdaptiveSpeed(
            double baseSpeedKmh,
            double speedMultiplier,
            double remainingKm,
            double routeDistanceKm,
            double phaseAgeSeconds
    ) {

        double cruiseSpeed =
                calculateCruiseSpeed(
                        baseSpeedKmh,
                        speedMultiplier,
                        routeDistanceKm
                );

        double accelerationLimit =
                INITIAL_SPEED
                        + Math.max(
                                0.0,
                                phaseAgeSeconds
                        )
                        * ACCELERATION_KMH_PER_SECOND;

        double remainingMeters =
                Math.max(
                        0.0,
                        remainingKm * 1000.0
                );

        double brakingLimit =
                Math.sqrt(
                        2.0
                                * BRAKING_ACCELERATION
                                * remainingMeters
                ) * 3.6;

        return Math.max(
                MIN_APPROACH_SPEED,
                Math.min(
                        cruiseSpeed,
                        Math.min(
                                accelerationLimit,
                                brakingLimit
                        )
                )
        );
    }

    // =====================================================
    // DISTANCE-BASED CRUISE SPEED
    // =====================================================

    private static double calculateCruiseSpeed(
            double baseSpeedKmh,
            double speedMultiplier,
            double routeDistanceKm
    ) {

        double distanceBonus =
                5.0 * Math.sqrt(
                        Math.max(
                                0.0,
                                routeDistanceKm
                        )
                );

        double calculatedSpeed =
                baseSpeedKmh
                        * speedMultiplier
                        + distanceBonus;

        return Math.max(
                MIN_CRUISE_SPEED,
                Math.min(
                        MAX_CRUISE_SPEED,
                        calculatedSpeed
                )
        );
    }

    // =====================================================
    // ETA COMPATIBILITY METHOD
    // =====================================================

    public static long estimateTravelSeconds(
            double baseSpeedKmh,
            double speedMultiplier,
            double remainingKm,
            double routeDistanceKm
    ) {

        return estimateTravelSeconds(
                baseSpeedKmh,
                speedMultiplier,
                remainingKm,
                routeDistanceKm,
                FULL_ACCELERATION_SECONDS
        );
    }

    // =====================================================
    // ESTIMATE ACTUAL REMAINING DELIVERY TIME
    // =====================================================

    public static long estimateTravelSeconds(
            double baseSpeedKmh,
            double speedMultiplier,
            double remainingKm,
            double routeDistanceKm,
            double phaseAgeSeconds
    ) {

        if (remainingKm <= 0.0) {

            return 0L;
        }

        double remainingMeters =
                remainingKm * 1000.0;

        double age =
                Math.max(
                        0.0,
                        phaseAgeSeconds
                );

        double totalSeconds = 0.0;

        double cruiseSpeed =
                calculateCruiseSpeed(
                        baseSpeedKmh,
                        speedMultiplier,
                        routeDistanceKm
                );

        // Acceleration stage.

        while (remainingMeters > 0.0
                && age < FULL_ACCELERATION_SECONDS) {

            double speedMetersPerSecond =
                    calculateAdaptiveSpeed(
                            baseSpeedKmh,
                            speedMultiplier,
                            remainingMeters / 1000.0,
                            routeDistanceKm,
                            age
                    ) / 3.6;

            double stepSeconds =
                    Math.min(
                            0.5,
                            remainingMeters
                                    / speedMetersPerSecond
                    );

            remainingMeters -=
                    speedMetersPerSecond
                            * stepSeconds;

            totalSeconds += stepSeconds;

            age += stepSeconds;
        }

        // Cruise stage.

        double cruiseMetersPerSecond =
                cruiseSpeed / 3.6;

        double brakingDistance =
                (cruiseMetersPerSecond
                        * cruiseMetersPerSecond)
                        / (2.0 * BRAKING_ACCELERATION);

        double approachMeters =
                Math.min(
                        remainingMeters,
                        Math.max(
                                160.0,
                                brakingDistance
                        )
                );

        double cruiseMeters =
                Math.max(
                        0.0,
                        remainingMeters - approachMeters
                );

        totalSeconds +=
                cruiseMeters / cruiseMetersPerSecond;

        remainingMeters = approachMeters;

        // Gradual braking near the destination.

        while (remainingMeters > 0.0) {

            double stepMeters =
                    Math.min(
                            1.0,
                            remainingMeters
                    );

            double sampleDistance =
                    Math.max(
                            0.0,
                            remainingMeters
                                    - stepMeters / 2.0
                    );

            double speedMetersPerSecond =
                    calculateAdaptiveSpeed(
                            baseSpeedKmh,
                            speedMultiplier,
                            sampleDistance / 1000.0,
                            routeDistanceKm,
                            FULL_ACCELERATION_SECONDS
                    ) / 3.6;

            totalSeconds +=
                    stepMeters / speedMetersPerSecond;

            remainingMeters -= stepMeters;
        }

        return (long) Math.ceil(totalSeconds);
    }

    // =====================================================
    // GET ACTUAL ORDER PHASE AGE
    // =====================================================

    private double getPhaseAgeSeconds(
            UUID orderId,
            DeliveryStatus status
    ) {

        if (jdbc == null) {

            return FULL_ACCELERATION_SECONDS;
        }

        String sql =
                status == DeliveryStatus.READY
                        ? """
                          SELECT assigned_at AS phase_started
                          FROM orders
                          WHERE id = ?
                          """
                        : """
                          SELECT picked_up_at AS phase_started
                          FROM orders
                          WHERE id = ?
                          """;

        return jdbc.query(
                sql,
                (rs, rowNum) -> {

                    OffsetDateTime phaseStarted =
                            rs.getObject(
                                    "phase_started",
                                    OffsetDateTime.class
                            );

                    if (phaseStarted == null) {

                        return 0.0;
                    }

                    return Math.max(
                            0.0,
                            Duration.between(
                                    phaseStarted.toInstant(),
                                    Instant.now()
                            ).toMillis() / 1000.0
                    );
                },
                orderId
        ).stream().findFirst().orElse(0.0);
    }

    // =====================================================
    // FIND DELIVERY WAITING FOR OTP
    // =====================================================

    private Optional<DeliveryTask> findWaitingDelivery(
            UUID riderId
    ) {

        if (jdbc == null) {

            return Optional.empty();
        }

        return jdbc.query(
                """
                SELECT
                    o.id,
                    o.pickup_lat,
                    o.pickup_lng,
                    o.delivery_lat,
                    o.delivery_lng

                FROM delivery_confirmations dc

                JOIN orders o
                    ON o.id = dc.order_id

                JOIN users restaurant
                    ON restaurant.id = o.restaurant_id

                WHERE dc.rider_id = ?

                  AND o.rider_id = dc.rider_id

                  AND dc.arrived_at IS NOT NULL

                  AND dc.verified_at IS NULL

                  AND o.status = 'PICKED_UP'

                  AND o.auto_managed = TRUE

                  AND restaurant.role = 'RESTAURANT'

                  AND restaurant.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                ORDER BY dc.arrived_at ASC

                LIMIT 1
                """,

                (rs, rowNum) -> new DeliveryTask(
                        rs.getObject(
                                "id",
                                UUID.class
                        ),
                        DeliveryStatus.AWAITING_CONFIRMATION,
                        rs.getDouble("pickup_lat"),
                        rs.getDouble("pickup_lng"),
                        rs.getDouble("delivery_lat"),
                        rs.getDouble("delivery_lng")
                ),

                riderId

        ).stream().findFirst();
    }

    // =====================================================
    // HOLD AT DESTINATION UNTIL OTP VERIFICATION
    // =====================================================

    private void holdAtDestination(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway
    ) {

        gateway.publishLocation(
                rider.riderId(),
                task.deliveryLat(),
                task.deliveryLng()
        );

        repository.update(
                rider.riderId(),
                task.deliveryLat(),
                task.deliveryLng(),
                SimulationState.MOVING_TO_CUSTOMER,
                task.orderId()
        );
    }

    // =====================================================
    // ARRIVAL TOLERANCE
    // =====================================================

    private double arrivalToleranceMeters() {

        return Math.max(
                0.0,
                Math.min(
                        properties.getArrivalToleranceMeters(),
                        0.25
                )
        );
    }

    // =====================================================
    // RESET IDLE RIDER
    // =====================================================

    private void markIdle(SimulatedRider rider) {

        repository.update(
                rider.riderId(),
                rider.lat(),
                rider.lng(),
                SimulationState.IDLE,
                null
        );
    }

    // =====================================================
    // CALCULATE ELAPSED SIMULATION TIME
    // =====================================================

    private double calculateElapsedSeconds(
            Instant previousTick,
            Instant now
    ) {

        double configuredSeconds =
                properties.getTickMillis() / 1000.0;

        if (previousTick == null) {

            return configuredSeconds;
        }

        double elapsed =
                Duration.between(
                        previousTick,
                        now
                ).toMillis() / 1000.0;

        return Math.max(
                0.0,
                Math.min(
                        elapsed,
                        configuredSeconds * 2.0
                )
        );
    }

    // =====================================================
    // DELIVERY STATUS
    // =====================================================

    public enum DeliveryStatus {

        READY,

        PICKED_UP,

        AWAITING_CONFIRMATION,

        TERMINAL
    }

    // =====================================================
    // PENDING OFFER
    // =====================================================

    public record PendingOffer(
            UUID offerId,
            UUID orderId,
            Instant createdAt,
            Instant expiresAt
    ) {
    }

    // =====================================================
    // DELIVERY TASK
    // =====================================================

    public record DeliveryTask(
            UUID orderId,
            DeliveryStatus status,
            double pickupLat,
            double pickupLng,
            double deliveryLat,
            double deliveryLng
    ) {
    }

    // =====================================================
    // SIMULATION GATEWAY CONTRACT
    // =====================================================

    public interface SimulationGateway {

        void publishLocation(
                UUID riderId,
                double lat,
                double lng
        );

        Optional<PendingOffer> findPendingDemoOffer(
                UUID riderId
        );

        void acceptOffer(
                UUID riderId,
                UUID offerId
        );

        Optional<DeliveryTask> findAssignedDemoOrder(
                UUID riderId
        );

        void markPickedUp(
                UUID riderId,
                UUID orderId
        );

        void markDelivered(
                UUID riderId,
                UUID orderId
        );
    }
}