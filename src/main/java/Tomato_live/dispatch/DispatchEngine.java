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

        this.offerTimeoutSeconds =
                offerTimeoutSeconds;
    }


    // ==========================================
    // PROCESS DISPATCH JOB
    // ==========================================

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


        // ======================================
        // CHECK ORDER STATE
        // ======================================

        if (order.getRiderId() != null

                || order.getStatus() != OrderStatus.READY) {

            job.complete(now);

            return;
        }


        // ======================================
        // HANDLE EXISTING OFFER
        // ======================================

        Optional<RiderOffer> pendingOffer =

                offerRepository.findActiveOfferForUpdate(

                        orderId,

                        OfferStatus.PENDING
                );

        if (pendingOffer.isPresent()) {

            RiderOffer offer =
                    pendingOffer.get();

            now = Instant.now();

            if (!offer.isExpired(now)) {

                job.scheduleNextAttempt(

                        offer.getExpiresAt(),

                        null
                );

                return;
            }

            expireOffer(

                    offer,

                    now
            );
        }

        job.recordAttempt();


        // ======================================
        // IDENTIFY ACTORS
        // ======================================

        User customer =

                users.findById(

                        order.getCustomerId()

                ).orElse(null);

        User restaurant =

                users.findById(

                        order.getRestaurantId()

                ).orElse(null);

        if (customer == null

                || restaurant == null) {

            scheduleRetry(

                    job,

                    "ORDER_ACTOR_UNAVAILABLE"
            );

            return;
        }


        // ======================================
        // IDENTIFY DELIVERY POOL
        // ======================================

        DeliveryPoolPolicy.Pool pool =

                DeliveryPoolPolicy.classify(

                        jdbc,

                        order,

                        customer,

                        restaurant
                );


        // ======================================
        // FIND NEAREST ONLINE RIDERS
        //
        // pickup coordinates point to the
        // first restaurant in the pickup route.
        // ======================================

        List<UUID> nearbyRiders =

                findCandidates(

                        order,

                        pool
                );

        if (nearbyRiders.isEmpty()) {

            scheduleRetry(

                    job,

                    "NO_NEARBY_ONLINE_RIDER"
            );

            return;
        }


        // ======================================
        // PREVIOUS OFFER HISTORY
        // ======================================

        List<RiderOffer> previousOffers =

                offerRepository

                        .findByOrderIdOrderByCreatedAtDesc(

                                orderId
                        );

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


        // Stable sorting preserves nearest-first
        // ordering among riders not yet tried.

        candidates.sort(

                Comparator.comparing(

                        latestOfferByRider::containsKey
                )
        );

        Map<UUID, User> riderAccounts =

                new HashMap<>();

        users.findAllById(candidates)

                .forEach(

                        user ->

                                riderAccounts.put(

                                        user.getId(),

                                        user
                                )
                );


        // ======================================
        // ATOMIC CAPACITY RESERVATION
        // ======================================

        for (UUID riderId : candidates) {

            if (!DeliveryPoolPolicy.matches(

                    pool,

                    riderAccounts.get(riderId)

            )) {

                continue;
            }

            RiderOffer previous =

                    latestOfferByRider.get(riderId);

            if (!canReoffer(previous)) {

                continue;
            }


            // Database row lock prevents multiple
            // dispatch jobs reserving the same slot.

            Optional<RiderProfile> available =

                    riderRepository

                            .findAvailableByIdForUpdateSkipLocked(

                                    riderId
                            );

            if (available.isEmpty()) {

                continue;
            }

            RiderProfile rider =

                    available.get();

            if (!rider.hasFreeCapacity()

                    || !locationService.isOnline(

                            riderId

                    )) {

                continue;
            }

            if (!canBatch(

                    order,

                    rider,

                    pool

            )) {

                continue;
            }


            // One customer order reserves one slot.
            // Pickup stops belong to the same order.

            rider.reserveSlot();

            RiderOffer offer =

                    new RiderOffer(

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


    // ==========================================
    // SURGE-AWARE CANDIDATE SEARCH
    // ==========================================

    private List<UUID> findCandidates(

            Order order,

            DeliveryPoolPolicy.Pool pool

    ) {

        List<UUID> nearbyRiders =

                locationService.findNearestOnlineRiders(

                        order.getPickupLat(),

                        order.getPickupLng(),

                        radiusKm
                );

        if (!optimization.isEnabled()

                || !optimization.isSurgeEnabled()) {

            return nearbyRiders;
        }


        // Evaluation uses the configured radius.

        if (pool.type()

                == DeliveryPoolPolicy.PoolType.EVALUATION) {

            return nearbyRiders;
        }

        Map<UUID, User> accounts =

                new HashMap<>();

        users.findAllById(nearbyRiders)

                .forEach(

                        user ->

                                accounts.put(

                                        user.getId(),

                                        user
                                )
                );

        List<UUID> eligiblePool =

                nearbyRiders.stream()

                        .filter(

                                riderId ->

                                        DeliveryPoolPolicy.matches(

                                                pool,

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

        int demand =

                (int) Math.min(

                        Integer.MAX_VALUE,

                        Math.max(

                                1L,

                                waitingOrders == null

                                        ? 0L

                                        : waitingOrders
                        )
                );

        SurgeDetectionService.SurgeSnapshot surge =

                surgeService.analyze(

                        demand,

                        eligiblePool.size(),

                        availableSlots
                );

        double maximumRadius =

                Math.max(

                        radiusKm,

                        optimization.getMaximumRadiusKm()
                );

        double targetRadius =

                Math.min(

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

        return locationService.findNearestOnlineRiders(

                order.getPickupLat(),

                order.getPickupLng(),

                targetRadius
        );
    }


    // ==========================================
    // AVAILABLE RIDER SLOTS
    // ==========================================

    private int countAvailableSlots(

            List<UUID> riderIds

    ) {

        if (riderIds.isEmpty()) {

            return 0;
        }

        String placeholders =

                String.join(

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

                        slots == null

                                ? 0L

                                : slots
                )
        );
    }


    // ==========================================
    // RIDER REOFFER COOLDOWN
    // ==========================================

    private boolean canReoffer(

            RiderOffer previous

    ) {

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


    // ==========================================
    // ROUTE-AWARE BATCHING
    // ==========================================

    private boolean canBatch(

            Order order,

            RiderProfile rider,

            DeliveryPoolPolicy.Pool pool

    ) {


        // Demo simulator processes one delivery
        // at a time.

        if (pool.type()

                == DeliveryPoolPolicy.PoolType.DEMO

                || pool.multiStop()) {

            return rider.getOccupiedSlots() == 0;
        }

        if (rider.getOccupiedSlots() == 0) {

            return true;
        }


        // Do not assign another delivery to a
        // rider currently holding a multi-stop order.

        List<Order> activeOrders =

                orderRepository

                        .findByRiderIdAndStatusIn(

                                rider.getUserId(),

                                List.of(

                                        OrderStatus.READY,

                                        OrderStatus.PICKED_UP
                                )
                        );

        boolean holdsMultiStop =

                activeOrders.stream()

                        .anyMatch(

                                active ->

                                        DeliveryPoolPolicy.hasPickupRoute(

                                                jdbc,

                                                active.getId()
                                        )
                        );

        if (holdsMultiStop) {

            return false;
        }


        // Existing baseline behavior.

        if (!optimization.isEnabled()

                || !optimization.isBatchingEnabled()) {

            return true;
        }

        if (rider.getOccupiedSlots() != 1) {

            return false;
        }

        if (activeOrders.size() != 1

                || activeOrders.getFirst().getStatus()

                        != OrderStatus.PICKED_UP) {

            return false;
        }

        var location =

                locationService.getLocation(

                        rider.getUserId()

                ).orElse(null);

        if (location == null

                || !location.online()) {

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


    // ==========================================
    // EXPIRE OFFER AND RELEASE CAPACITY
    // ==========================================

    private void expireOffer(

            RiderOffer offer,

            Instant now

    ) {

        RiderProfile rider =

                riderRepository

                        .findByIdForUpdate(

                                offer.getRiderId()
                        )

                        .orElseThrow(

                                () -> new IllegalStateException(

                                        "Reserved rider profile is missing"
                                )
                        );

        offer.expire(now);

        rider.releaseSlot();

        offerRepository.saveAndFlush(offer);
    }


    // ==========================================
    // SCHEDULE RETRY
    // ==========================================

    private void scheduleRetry(

            DispatchJob job,

            String reason

    ) {

        job.scheduleNextAttempt(

                Instant.now().plusSeconds(

                        RETRY_SECONDS
                ),

                reason
        );
    }


    // ==========================================
    // RECOVERY AFTER PROCESSING FAILURE
    // ==========================================

    @Transactional(

            propagation =
                    Propagation.REQUIRES_NEW
    )
    public void retryAfterFailure(

            UUID orderId

    ) {

        Order order =

                orderRepository.findByIdForUpdate(

                        orderId

                ).orElse(null);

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