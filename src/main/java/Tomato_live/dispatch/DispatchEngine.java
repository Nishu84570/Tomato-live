package Tomato_live.dispatch;

import Tomato_live.dispatch.optimization.BatchingPolicyService;
import Tomato_live.dispatch.optimization.DispatchOptimizationProperties;
import Tomato_live.dispatch.optimization.RouteOptimizationService;
import Tomato_live.dispatch.optimization.SurgeDetectionService;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;

import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class DispatchEngine {

    private static final long RETRY_SECONDS = 2;

    private static final long RIDER_REOFFER_COOLDOWN_SECONDS = 30;

    private final OrderRepository orderRepository;
    private final RiderProfileRepository riderRepository;
    private final RiderOfferRepository offerRepository;
    private final DispatchJobRepository jobRepository;
    private final RiderLocationService locationService;

    private final UserRepository users;
    private final DispatchOptimizationProperties optimization;
    private final BatchingPolicyService batching;
    private final SurgeDetectionService surgeService;
    private final JdbcTemplate jdbc;

    private final double radiusKm;
    private final long offerTimeoutSeconds;

    public DispatchEngine(
            OrderRepository orderRepository,
            RiderProfileRepository riderRepository,
            RiderOfferRepository offerRepository,
            DispatchJobRepository jobRepository,
            RiderLocationService locationService,
            UserRepository users,
            DispatchOptimizationProperties optimization,
            BatchingPolicyService batching,
            SurgeDetectionService surgeService,
            JdbcTemplate jdbc,

            @Value("${tomato.dispatch.radius-km:5}")
            double radiusKm,

            @Value("${tomato.dispatch.offer-timeout-seconds:30}")
            long offerTimeoutSeconds
    ) {
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.jobRepository = jobRepository;
        this.locationService = locationService;
        this.users = users;
        this.optimization = optimization;
        this.batching = batching;
        this.surgeService = surgeService;
        this.jdbc = jdbc;
        this.radiusKm = radiusKm;
        this.offerTimeoutSeconds = offerTimeoutSeconds;
    }

    // Process a queued order

    @Transactional
    public void processOrder(UUID orderId) {

        Order order =
                orderRepository.findByIdForUpdate(orderId)
                        .orElse(null);

        if (order == null) {
            return;
        }

        DispatchJob job =
                jobRepository.findById(orderId)
                        .orElse(null);

        if (job == null || job.isCompleted()) {
            return;
        }

        Instant now = Instant.now();

        if (!job.isDue(now)) {
            return;
        }

        // Stop dispatch when assignment is already complete.

        if (order.getRiderId() != null
                || order.getStatus() != OrderStatus.READY) {

            job.complete(now);

            return;
        }

        // Handle existing pending offer.

        Optional<RiderOffer> pendingOffer =
                offerRepository.findActiveOfferForUpdate(
                        orderId,
                        OfferStatus.PENDING
                );

        if (pendingOffer.isPresent()) {

            RiderOffer offer = pendingOffer.get();

            now = Instant.now();

            if (!offer.isExpired(now)) {

                job.scheduleNextAttempt(
                        offer.getExpiresAt(),
                        null
                );

                return;
            }

            expireOffer(offer, now);
        }

        job.recordAttempt();

        User customer =
                users.findById(order.getCustomerId())
                        .orElse(null);

        User restaurant =
                users.findById(order.getRestaurantId())
                        .orElse(null);

        if (customer == null || restaurant == null) {

            scheduleRetry(
                    job,
                    "ORDER_ACTOR_UNAVAILABLE"
            );

            return;
        }

        // Find nearest riders using adaptive search radius.

        List<UUID> nearbyRiders =
                findCandidates(
                        order,
                        customer,
                        restaurant
                );

        if (nearbyRiders.isEmpty()) {

            scheduleRetry(
                    job,
                    "NO_NEARBY_ONLINE_RIDER"
            );

            return;
        }

        // Retrieve previous offer history.

        List<RiderOffer> previousOffers =
                offerRepository
                        .findByOrderIdOrderByCreatedAtDesc(orderId);

        Map<UUID, RiderOffer> latestOfferByRider =
                new HashMap<>();

        for (RiderOffer offer : previousOffers) {

            latestOfferByRider.putIfAbsent(
                    offer.getRiderId(),
                    offer
            );
        }

        List<UUID> candidates =
                new ArrayList<>(nearbyRiders);

        // Prefer previously untried riders.
        // Stable sort preserves nearby ordering.

        candidates.sort(
                Comparator.comparing(
                        latestOfferByRider::containsKey
                )
        );

        Map<UUID, User> riderAccounts =
                new HashMap<>();

        users.findAllById(candidates)
                .forEach(user ->
                        riderAccounts.put(user.getId(), user)
                );

        for (UUID riderId : candidates) {

            if (!sameActorPool(
                    customer,
                    restaurant,
                    riderAccounts.get(riderId)
            )) {

                continue;
            }

            RiderOffer previous =
                    latestOfferByRider.get(riderId);

            if (!canReoffer(previous)) {
                continue;
            }

            // Lock available rider without waiting for another
            // dispatch transaction.

            Optional<RiderProfile> available =
                    riderRepository
                            .findAvailableByIdForUpdateSkipLocked(
                                    riderId
                            );

            if (available.isEmpty()) {
                continue;
            }

            RiderProfile rider = available.get();

            // Validate online status and capacity again
            // while holding the rider row lock.

            if (!rider.hasFreeCapacity()
                    || !locationService.isOnline(riderId)) {

                continue;
            }

            if (!canBatch(order, rider, restaurant)) {
                continue;
            }

            // Reserve exactly one delivery capacity slot.

            rider.reserveSlot();

            RiderOffer offer = new RiderOffer(
                    order.getId(),
                    riderId,
                    Instant.now(),
                    offerTimeoutSeconds
            );

            offerRepository.saveAndFlush(offer);

            job.scheduleNextAttempt(
                    offer.getExpiresAt(),
                    null
            );

            return;
        }

        scheduleRetry(
                job,
                "NO_ELIGIBLE_RIDER"
        );
    }

    // Surge-aware candidate selection

    private List<UUID> findCandidates(
            Order order,
            User customer,
            User restaurant
    ) {

        List<UUID> nearbyRiders =
                locationService.findNearestOnlineRiders(
                        order.getPickupLat(),
                        order.getPickupLng(),
                        radiusKm
                );

        // Preserve baseline dispatch behavior if optimization
        // has not been enabled.

        if (!optimization.isEnabled()
                || !optimization.isSurgeEnabled()) {

            return nearbyRiders;
        }

        // Evaluation riders remain under the normal
        // configured radius.

        if (isEvaluationOrder(customer, restaurant)) {
            return nearbyRiders;
        }

        Map<UUID, User> accounts =
                new HashMap<>();

        users.findAllById(nearbyRiders)
                .forEach(user ->
                        accounts.put(user.getId(), user)
                );

        List<UUID> eligiblePool =
                nearbyRiders.stream()
                        .filter(riderId ->
                                sameActorPool(
                                        customer,
                                        restaurant,
                                        accounts.get(riderId)
                                )
                        )
                        .toList();

        int availableSlots =
                countAvailableSlots(eligiblePool);

        Long waitingOrders = jdbc.queryForObject(
                """
                SELECT COUNT(*)

                FROM orders

                WHERE restaurant_id = ?

                  AND status = 'READY'

                  AND rider_id IS NULL
                """,

                Long.class,

                order.getRestaurantId()
        );

        int demand = (int) Math.min(
                Integer.MAX_VALUE,
                Math.max(
                        1L,
                        waitingOrders == null ? 0L : waitingOrders
                )
        );

        SurgeDetectionService.SurgeSnapshot surge =
                surgeService.analyze(
                        demand,
                        eligiblePool.size(),
                        availableSlots
                );

        double maximumRadius = Math.max(
                radiusKm,
                optimization.getMaximumRadiusKm()
        );

        double targetRadius = Math.min(
                maximumRadius,

                Math.max(
                        radiusKm,
                        surge.recommendedRadiusKm()
                )
        );

        if (!Double.isFinite(targetRadius)
                || targetRadius <= radiusKm) {

            return nearbyRiders;
        }

        // Redis returns the enlarged candidate list
        // in nearest-first order.

        return locationService.findNearestOnlineRiders(
                order.getPickupLat(),
                order.getPickupLng(),
                targetRadius
        );
    }

    // Read available capacity without loading managed
    // JPA rider entities before row locking.

    private int countAvailableSlots(List<UUID> riderIds) {

        if (riderIds.isEmpty()) {
            return 0;
        }

        String placeholders = String.join(
                ",",
                Collections.nCopies(
                        riderIds.size(),
                        "?"
                )
        );

        String sql =
                """
                SELECT COALESCE(
                    SUM(capacity - occupied_slots),
                    0
                )

                FROM rider_profiles

                WHERE available = TRUE

                  AND occupied_slots < capacity

                  AND user_id IN (
                """
                + placeholders
                + ")";

        Long slots = jdbc.queryForObject(
                sql,
                Long.class,
                riderIds.toArray()
        );

        return (int) Math.min(
                Integer.MAX_VALUE,

                Math.max(
                        0L,
                        slots == null ? 0L : slots
                )
        );
    }

    // Prevent immediate offers to riders who recently
    // rejected or timed out.

    private boolean canReoffer(RiderOffer previous) {

        if (previous == null) {
            return true;
        }

        Instant lastResponse =
                previous.getRespondedAt() != null
                        ? previous.getRespondedAt()
                        : previous.getCreatedAt();

        return !Instant.now().isBefore(
                lastResponse.plusSeconds(
                        RIDER_REOFFER_COOLDOWN_SECONDS
                )
        );
    }

    // Separate evaluation, demo and normal delivery pools.

    private boolean sameActorPool(
            User customer,
            User restaurant,
            User rider
    ) {
        if (rider == null
                || !rider.isEnabled()
                || !"RIDER".equals(rider.getRole().name())) {

            return false;
        }

        if (isEvaluationOrder(customer, restaurant)) {

            return reserved(
                    rider.getEmail(),
                    "eval-"
            );
        }

        if (reserved(
                restaurant.getEmail(),
                "demo-restaurant-"
        )) {

            return reserved(
                    rider.getEmail(),
                    "demo-rider-"
            );
        }

        return !reserved(rider.getEmail(), "eval-")

                && !reserved(
                        rider.getEmail(),
                        "demo-rider-"
                );
    }

    private boolean isEvaluationOrder(
            User customer,
            User restaurant
    ) {
        return reserved(customer.getEmail(), "eval-")

                && reserved(
                        restaurant.getEmail(),
                        "eval-"
                );
    }

    private boolean reserved(
            String email,
            String prefix
    ) {
        return email != null

                && email.startsWith(prefix)

                && email.endsWith("@tomato.invalid");
    }

    // Route-aware batching

    private boolean canBatch(
            Order order,
            RiderProfile rider,
            User restaurant
    ) {

        // Demo rider movement service handles one order at a time.

        if (reserved(
                restaurant.getEmail(),
                "demo-restaurant-"
        )) {

            return rider.getOccupiedSlots() == 0;
        }

        if (!optimization.isEnabled()
                || !optimization.isBatchingEnabled()) {

            return true;
        }

        if (rider.getOccupiedSlots() == 0) {
            return true;
        }

        if (rider.getOccupiedSlots() != 1) {
            return false;
        }

        List<Order> activeOrders =
                orderRepository.findByRiderIdAndStatusIn(

                        rider.getUserId(),

                        List.of(
                                OrderStatus.READY,
                                OrderStatus.PICKED_UP
                        )
                );

        if (activeOrders.size() != 1

                || activeOrders.getFirst().getStatus()
                        != OrderStatus.PICKED_UP) {

            return false;
        }

        var location =
                locationService
                        .getLocation(rider.getUserId())
                        .orElse(null);

        if (location == null || !location.online()) {
            return false;
        }

        Order existingOrder =
                activeOrders.getFirst();

        BatchingPolicyService.BatchRequest request =
                new BatchingPolicyService.BatchRequest(

                        rider.getCapacity(),

                        rider.getOccupiedSlots(),

                        true,

                        point(
                                location.lat(),
                                location.lng()
                        ),

                        point(
                                existingOrder.getDeliveryLat(),
                                existingOrder.getDeliveryLng()
                        ),

                        point(
                                order.getPickupLat(),
                                order.getPickupLng()
                        ),

                        point(
                                order.getDeliveryLat(),
                                order.getDeliveryLng()
                        )
                );

        return batching.evaluate(request).allowed();
    }

    private RouteOptimizationService.Point point(
            double lat,
            double lng
    ) {
        return new RouteOptimizationService.Point(
                lat,
                lng
        );
    }

    // Expire offer and release its reservation.

    private void expireOffer(
            RiderOffer offer,
            Instant now
    ) {

        RiderProfile rider =
                riderRepository
                        .findByIdForUpdate(offer.getRiderId())
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Reserved rider profile is missing"
                                )
                        );

        offer.expire(now);

        rider.releaseSlot();

        offerRepository.saveAndFlush(offer);
    }

    private void scheduleRetry(
            DispatchJob job,
            String reason
    ) {

        job.scheduleNextAttempt(
                Instant.now().plusSeconds(RETRY_SECONDS),
                reason
        );
    }

    // Independent recovery transaction for failed jobs.

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void retryAfterFailure(UUID orderId) {

        Order order =
                orderRepository.findByIdForUpdate(orderId)
                        .orElse(null);

        if (order == null) {
            return;
        }

        DispatchJob job =
                jobRepository.findById(orderId)
                        .orElse(null);

        Instant now = Instant.now();

        if (job == null || !job.isDue(now)) {
            return;
        }

        if (order.getRiderId() != null
                || order.getStatus() != OrderStatus.READY) {

            job.complete(now);

            return;
        }

        job.recordAttempt();

        job.scheduleNextAttempt(
                now.plusSeconds(5),
                "DISPATCH_PROCESSING_FAILURE"
        );
    }
}