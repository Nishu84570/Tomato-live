package Tomato_live.simulation;

import Tomato_live.common.GeoDistanceUtil;

import Tomato_live.simulation.SimulatedRiderRepository.SimulatedRider;
import Tomato_live.simulation.SimulatedRiderRepository.SimulationState;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class AutonomousRiderService {

    private final SimulatedRiderRepository repository;

    private final RiderMovementService movementService;

    private final SimulationProperties properties;

    private final ObjectProvider<SimulationGateway>
            gatewayProvider;

    private final SimulationPickupWaitService waitService;

    // ==========================================
    // LEGACY CONSTRUCTOR
    // ==========================================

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

    // ==========================================
    // SPRING CONSTRUCTOR
    // ==========================================

    @Autowired
    public AutonomousRiderService(
            SimulatedRiderRepository repository,
            RiderMovementService movementService,
            SimulationProperties properties,
            ObjectProvider<SimulationGateway> gatewayProvider,
            SimulationPickupWaitService waitService
    ) {
        this.repository = repository;
        this.movementService = movementService;
        this.properties = properties;
        this.gatewayProvider = gatewayProvider;
        this.waitService = waitService;
    }

    // ==========================================
    // INTEGRATION AVAILABILITY
    // ==========================================

    public boolean isIntegrationReady() {
        return gatewayProvider.getIfAvailable() != null;
    }

    // ==========================================
    // PROCESS RIDER TICK
    // ==========================================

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

        SimulatedRider rider =
                optionalRider.get();

        Instant now = Instant.now();

        // Prevent duplicate simulation ticks.

        if (
                rider.lastTickAt() != null
                &&
                Duration.between(
                        rider.lastTickAt(),
                        now
                ).toMillis() < properties.getTickMillis()
        ) {
            return;
        }

        double elapsedSeconds =
                calculateElapsedSeconds(
                        rider.lastTickAt(),
                        now
                );

        Optional<DeliveryTask> optionalTask =
                gateway.findAssignedDemoOrder(
                        rider.riderId()
                );

        if (optionalTask.isEmpty()) {

            processIdleRider(
                    rider,
                    gateway,
                    now
            );

            return;
        }

        DeliveryTask task = optionalTask.get();

        /*
         * Also initialize newly assigned demo orders
         * when assignment occurs outside this tick.
         */

        if (
                initializeFirstPickupIfNew(
                        rider,
                        task,
                        gateway
                )
        ) {
            return;
        }

        switch (task.status()) {

            case READY -> moveToPickup(
                    rider,
                    task,
                    gateway,
                    elapsedSeconds,
                    now
            );

            case PICKED_UP -> moveToCustomer(
                    rider,
                    task,
                    gateway,
                    elapsedSeconds
            );

            case AWAITING_CONFIRMATION -> holdAtDestination(
                    rider,
                    task,
                    gateway
            );

            case TERMINAL -> {

                gateway.publishLocation(
                        rider.riderId(),
                        rider.lat(),
                        rider.lng()
                );

                markIdle(rider);
            }
        }
    }

    // ==========================================
    // PROCESS IDLE RIDER
    // ==========================================

    private void processIdleRider(
            SimulatedRider rider,
            SimulationGateway gateway,
            Instant now
    ) {

        clearRiderWait(rider.riderId());

        Optional<PendingOffer> optionalOffer =
                gateway.findPendingDemoOffer(
                        rider.riderId()
                );

        if (optionalOffer.isEmpty()) {

            publishIdleLocation(
                    rider,
                    gateway
            );

            return;
        }

        PendingOffer offer = optionalOffer.get();

        if (!now.isBefore(offer.expiresAt())) {

            publishIdleLocation(
                    rider,
                    gateway
            );

            return;
        }

        Instant acceptanceTime =
                offer.createdAt().plusSeconds(
                        properties.getOfferAcceptanceDelaySeconds()
                );

        if (now.isBefore(acceptanceTime)) {

            publishIdleLocation(
                    rider,
                    gateway
            );

            return;
        }

        /*
         * Existing offer service remains responsible
         * for atomic assignment, offer expiry and capacity.
         */

        gateway.acceptOffer(
                rider.riderId(),
                offer.offerId()
        );

        Optional<DeliveryTask> acceptedOrder =
                gateway.findAssignedDemoOrder(
                        rider.riderId()
                );

        if (acceptedOrder.isEmpty()) {

            publishIdleLocation(
                    rider,
                    gateway
            );

            return;
        }

        DeliveryTask task = acceptedOrder.get();

        if (task.status() == DeliveryStatus.TERMINAL) {

            publishIdleLocation(
                    rider,
                    gateway
            );

            return;
        }

        /*
         * IMPORTANT:
         *
         * Initialize a newly accepted demo delivery
         * directly at its first pickup restaurant.
         *
         * Do not simulate movement from the previous
         * customer's destination to the first restaurant.
         *
         * This only affects simulated demo deliveries.
         */

        if (
                offer.orderId().equals(task.orderId())
                &&
                initializeFirstPickupIfNew(
                        rider,
                        task,
                        gateway
                )
        ) {
            return;
        }

        // Preserve existing compatibility behaviour.

        SimulationState state =
                task.status() == DeliveryStatus.READY

                        ? SimulationState.MOVING_TO_PICKUP

                        : SimulationState.MOVING_TO_CUSTOMER;

        repository.update(
                rider.riderId(),
                rider.lat(),
                rider.lng(),
                state,
                task.orderId()
        );

        gateway.publishLocation(
                rider.riderId(),
                rider.lat(),
                rider.lng()
        );
    }

    // ==========================================
    // INITIALIZE FIRST RESTAURANT PICKUP
    // ==========================================

    private boolean initializeFirstPickupIfNew(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway
    ) {

        /*
         * Preserve legacy isolated-test behaviour
         * when the pickup wait service is unavailable.
         */

        if (waitService == null) {
            return false;
        }

        if (task.status() != DeliveryStatus.READY) {
            return false;
        }

        boolean firstPickup =
                task.pickupStopNo() == null
                ||
                task.pickupStopNo() <= 1;

        if (!firstPickup) {
            return false;
        }

        /*
         * Never reposition a rider already working
         * on the same order.
         *
         * This prevents restarting the pickup wait
         * on every simulation tick.
         */

        if (task.orderId().equals(rider.activeOrderId())) {
            return false;
        }

        /*
         * Initialize the new demo route at the restaurant.
         * Subsequent GPS movement starts after food pickup.
         */

        Optional<SimulationPickupWaitService.PickupWait>
                existingWait = waitService.find(
                        rider.riderId(),
                        task.orderId(),
                        task.pickupStopNo()
                );

        if (existingWait.isEmpty()) {

            clearRiderWait(rider.riderId());

            waitService.begin(
                    rider.riderId(),
                    task.orderId(),
                    task.pickupStopNo()
            );
        }

        holdAtRestaurant(
                rider,
                task,
                gateway
        );

        return true;
    }

    // ==========================================
    // MOVE TO CURRENT RESTAURANT
    // ==========================================

    private void moveToPickup(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway,
            double elapsedSeconds,
            Instant now
    ) {

        /*
         * If rider is collecting food,
         * do not calculate or apply movement.
         */

        if (waitService != null) {

            Optional<SimulationPickupWaitService.PickupWait>
                    activeWait = waitService.find(
                            rider.riderId(),
                            task.orderId(),
                            task.pickupStopNo()
                    );

            if (activeWait.isPresent()) {

                waitAtRestaurant(
                        rider,
                        task,
                        gateway,
                        activeWait.get(),
                        now
                );

                return;
            }
        }

        /*
         * This movement is used for subsequent
         * restaurants and already active pickup journeys.
         */

        double distanceKm =
                GeoDistanceUtil.distanceInKm(
                        rider.lat(),
                        rider.lng(),
                        task.pickupLat(),
                        task.pickupLng()
                );

        boolean initialPickup =
                task.pickupStopNo() == null
                ||
                task.pickupStopNo() <= 1;

        double adaptiveSpeed =
                AdaptiveRiderSpeed.pickupSpeed(
                        distanceKm,
                        rider.speedKmh(),
                        properties.getSpeedMultiplier(),
                        initialPickup,
                        task.assignedAt(),
                        now
                );

        RiderMovementService.MovementResult movement =
                movementService.moveTowards(
                        rider.lat(),
                        rider.lng(),
                        task.pickupLat(),
                        task.pickupLng(),
                        adaptiveSpeed,
                        elapsedSeconds,
                        properties.getSpeedMultiplier(),
                        properties.getArrivalToleranceMeters()
                );

        if (movement.arrived()) {

            // Start pickup waiting at the next restaurant.

            if (waitService != null) {

                waitService.begin(
                        rider.riderId(),
                        task.orderId(),
                        task.pickupStopNo()
                );

                holdAtRestaurant(
                        rider,
                        task,
                        gateway
                );

                return;
            }

            // Legacy isolated-test compatibility.

            gateway.publishLocation(
                    rider.riderId(),
                    movement.lat(),
                    movement.lng()
            );

            completeRestaurantPickup(
                    rider,
                    task,
                    gateway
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

        gateway.publishLocation(
                rider.riderId(),
                movement.lat(),
                movement.lng()
        );
    }

    // ==========================================
    // RESTAURANT PICKUP WAIT
    // ==========================================

    private void waitAtRestaurant(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway,
            SimulationPickupWaitService.PickupWait wait,
            Instant now
    ) {

        /*
         * The existing wait service controls
         * the 25-second pickup duration.
         */

        if (!wait.completed(now)) {

            holdAtRestaurant(
                    rider,
                    task,
                    gateway
            );

            return;
        }

        completeRestaurantPickup(
                rider,
                task,
                gateway
        );
    }

    // ==========================================
    // HOLD AT RESTAURANT
    // ==========================================

    private void holdAtRestaurant(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway
    ) {

        /*
         * Publish exactly the same coordinates
         * throughout the pickup wait.
         *
         * No movement calculation takes place here.
         */

        repository.update(
                rider.riderId(),
                task.pickupLat(),
                task.pickupLng(),
                SimulationState.MOVING_TO_PICKUP,
                task.orderId()
        );

        gateway.publishLocation(
                rider.riderId(),
                task.pickupLat(),
                task.pickupLng()
        );
    }

    // ==========================================
    // COMPLETE RESTAURANT PICKUP
    // ==========================================

    private void completeRestaurantPickup(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway
    ) {

        /*
         * Existing gateway validates:
         *
         * - Assigned rider
         * - Correct restaurant sequence
         * - Legal order transitions
         * - Single or multiple restaurant pickup
         */

        gateway.markPickedUp(
                rider.riderId(),
                task.orderId()
        );

        if (waitService != null) {

            waitService.clear(
                    rider.riderId(),
                    task.orderId(),
                    task.pickupStopNo()
            );
        }

        Optional<DeliveryTask> nextTask =
                gateway.findAssignedDemoOrder(
                        rider.riderId()
                );

        /*
         * If another restaurant remains,
         * continue to that restaurant.
         *
         * Otherwise move to customer destination.
         */

        SimulationState nextState =
                nextTask.isPresent()
                &&
                nextTask.get().status() == DeliveryStatus.READY

                        ? SimulationState.MOVING_TO_PICKUP

                        : SimulationState.MOVING_TO_CUSTOMER;

        repository.update(
                rider.riderId(),
                task.pickupLat(),
                task.pickupLng(),
                nextState,
                task.orderId()
        );

        gateway.publishLocation(
                rider.riderId(),
                task.pickupLat(),
                task.pickupLng()
        );
    }

    // ==========================================
    // MOVE TO CUSTOMER
    // ==========================================

    private void moveToCustomer(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway,
            double elapsedSeconds
    ) {

        clearRiderWait(rider.riderId());

        double distanceKm =
                GeoDistanceUtil.distanceInKm(
                        rider.lat(),
                        rider.lng(),
                        task.deliveryLat(),
                        task.deliveryLng()
                );

        double adaptiveSpeed =
                AdaptiveRiderSpeed.deliverySpeed(
                        distanceKm,
                        rider.speedKmh(),
                        properties.getSpeedMultiplier()
                );

        /*
         * Existing adaptive speed controls
         * smooth movement and deceleration.
         */

        RiderMovementService.MovementResult movement =
                movementService.moveTowards(
                        rider.lat(),
                        rider.lng(),
                        task.deliveryLat(),
                        task.deliveryLng(),
                        adaptiveSpeed,
                        elapsedSeconds,
                        properties.getSpeedMultiplier(),
                        properties.getArrivalToleranceMeters()
                );

        if (movement.arrived()) {

            /*
             * Existing gateway triggers arrival
             * and OTP verification.
             *
             * Order must not be marked DELIVERED
             * before successful customer confirmation.
             */

            gateway.markDelivered(
                    rider.riderId(),
                    task.orderId()
            );

            holdAtDestination(
                    rider,
                    task,
                    gateway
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

        gateway.publishLocation(
                rider.riderId(),
                movement.lat(),
                movement.lng()
        );
    }

    // ==========================================
    // HOLD AT DESTINATION UNTIL OTP
    // ==========================================

    private void holdAtDestination(
            SimulatedRider rider,
            DeliveryTask task,
            SimulationGateway gateway
    ) {

        clearRiderWait(rider.riderId());

        /*
         * Rider remains at the customer destination.
         * Do not travel back to any restaurant.
         */

        repository.update(
                rider.riderId(),
                task.deliveryLat(),
                task.deliveryLng(),
                SimulationState.MOVING_TO_CUSTOMER,
                task.orderId()
        );

        gateway.publishLocation(
                rider.riderId(),
                task.deliveryLat(),
                task.deliveryLng()
        );
    }

    // ==========================================
    // IDLE HEARTBEAT
    // ==========================================

    private void publishIdleLocation(
            SimulatedRider rider,
            SimulationGateway gateway
    ) {

        gateway.publishLocation(
                rider.riderId(),
                rider.lat(),
                rider.lng()
        );

        markIdle(rider);
    }

    // ==========================================
    // RESET IDLE RIDER
    // ==========================================

    private void markIdle(
            SimulatedRider rider
    ) {

        clearRiderWait(
                rider.riderId()
        );

        repository.update(
                rider.riderId(),
                rider.lat(),
                rider.lng(),
                SimulationState.IDLE,
                null
        );
    }

    private void clearRiderWait(
            UUID riderId
    ) {

        if (waitService != null) {

            waitService.clearRider(riderId);
        }
    }

    // ==========================================
    // ELAPSED SIMULATION TIME
    // ==========================================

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

    // ==========================================
    // DELIVERY STATUS
    // ==========================================

    public enum DeliveryStatus {

        READY,

        PICKED_UP,

        AWAITING_CONFIRMATION,

        TERMINAL
    }

    // ==========================================
    // PENDING OFFER
    // ==========================================

    public record PendingOffer(

            UUID offerId,

            UUID orderId,

            Instant createdAt,

            Instant expiresAt

    ) {
    }

    // ==========================================
    // DELIVERY TASK
    // ==========================================

    public record DeliveryTask(

            UUID orderId,

            DeliveryStatus status,

            double pickupLat,

            double pickupLng,

            double deliveryLat,

            double deliveryLng,

            Integer pickupStopNo,

            Instant assignedAt

    ) {

        // Preserve six-argument constructor.

        public DeliveryTask(
                UUID orderId,
                DeliveryStatus status,
                double pickupLat,
                double pickupLng,
                double deliveryLat,
                double deliveryLng
        ) {

            this(
                    orderId,
                    status,
                    pickupLat,
                    pickupLng,
                    deliveryLat,
                    deliveryLng,
                    null,
                    null
            );
        }
    }

    // ==========================================
    // SIMULATION GATEWAY CONTRACT
    // ==========================================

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