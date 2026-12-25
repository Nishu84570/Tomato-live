package Tomato_live.tracking;

import Tomato_live.common.GeoDistanceUtil;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderPickupRouteService;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderLocationService.RiderLocation;

import Tomato_live.simulation.AdaptiveRiderSpeed;
import Tomato_live.simulation.SimulationPickupWaitService;

import Tomato_live.tracking.dto.TrackingResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class TrackingService {

    private static final double ROAD_FACTOR = 1.25;

    private static final double NORMAL_SPEED_KMH = 22.0;

    private final OrderRepository orderRepository;

    private final OrderAuthorizationService authorizationService;

    private final RiderLocationService locationService;

    private final EtaService etaService;

    private final JdbcTemplate jdbc;

    private final PickupTimelineService timelineService;

    // ==========================================
    // ORIGINAL CONSTRUCTOR COMPATIBILITY
    // ==========================================

    public TrackingService(
            OrderRepository orderRepository,
            OrderAuthorizationService authorizationService,
            RiderLocationService locationService,
            EtaService etaService
    ) {

        this(
                orderRepository,
                authorizationService,
                locationService,
                etaService,
                null,
                null
        );
    }

    // Previous multi-restaurant constructor.

    public TrackingService(
            OrderRepository orderRepository,
            OrderAuthorizationService authorizationService,
            RiderLocationService locationService,
            EtaService etaService,
            OrderPickupRouteService routeService,
            PickupRouteMetrics routeMetrics,
            JdbcTemplate jdbc
    ) {

        this(
                orderRepository,
                authorizationService,
                locationService,
                etaService,
                jdbc,
                jdbc == null
                        ? null
                        : new PickupTimelineService(jdbc)
        );
    }

    @Autowired
    public TrackingService(
            OrderRepository orderRepository,
            OrderAuthorizationService authorizationService,
            RiderLocationService locationService,
            EtaService etaService,
            JdbcTemplate jdbc,
            PickupTimelineService timelineService
    ) {

        this.orderRepository = orderRepository;

        this.authorizationService = authorizationService;

        this.locationService = locationService;

        this.etaService = etaService;

        this.jdbc = jdbc;

        this.timelineService = timelineService;
    }

    // ==========================================
    // MAIN TRACKING SNAPSHOT
    // ==========================================

    @Transactional(readOnly = true)
    public TrackingResponse getTracking(
            UUID orderId,
            Jwt jwt
    ) {

        Order order =
                orderRepository.findById(orderId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Order not found"
                                )
                        );

        authorizationService.validateReadAccess(
                order,
                jwt
        );

        Instant now = Instant.now();

        TrackingMetadata metadata =
                loadMetadata(orderId);

        List<PickupTimelineService.TimelineStop> timeline =
                timelineService == null

                        ? List.of()

                        : timelineService.getTimeline(orderId);

        boolean delivered =
                order.getStatus() == OrderStatus.DELIVERED;

        boolean cancelled =
                order.getStatus() == OrderStatus.CANCELLED;

        boolean terminal =
                delivered || cancelled;

        boolean arrived =
                !terminal
                        && order.getStatus() == OrderStatus.PICKED_UP
                        && metadata.arrivedAt() != null;

        Optional<RiderLocation> location =
                Optional.empty();

        if (!terminal
                && order.getRiderId() != null) {

            location =
                    locationService.getLocation(
                            order.getRiderId()
                    );
        }

        List<PickupTimelineService.TimelineStop> remainingStops =
                timeline.stream()

                        .filter(stop ->
                                stop.collectedAt() == null
                        )

                        .toList();

        PickupTimelineService.TimelineStop currentStop =
                remainingStops.isEmpty()
                        ? null
                        : remainingStops.getFirst();

        boolean simulated =
                order.isAutoManaged()
                        && metadata.simulated();

        boolean waiting =
                !terminal

                        && order.getStatus() == OrderStatus.READY

                        && simulated

                        && metadata.pickupArrivedAt() != null

                        && (
                            currentStop == null
                            || metadata.waitStopNumber()
                                == currentStop.stopNo()
                        );

        Instant pickupWaitUntil =
                waiting

                        ? metadata.pickupArrivedAt()
                            .plusSeconds(
                                    SimulationPickupWaitService
                                            .PICKUP_WAIT_SECONDS
                            )

                        : null;

        EtaService.EtaEstimate eta =
                calculateEta(
                        order,
                        location,
                        timeline,
                        remainingStops,
                        metadata,
                        simulated,
                        arrived,
                        waiting,
                        pickupWaitUntil,
                        now
                );

        TrackingResponse.Location riderPosition =
                location.map(rider ->
                        new TrackingResponse.Location(
                                rider.lat(),
                                rider.lng(),
                                rider.online(),
                                rider.lastSeen()
                        )
                ).orElse(null);

        // Freeze marker at the restaurant during actual pickup.

        if (waiting && riderPosition != null) {

            riderPosition =
                    new TrackingResponse.Location(

                            currentStop == null
                                    ? order.getPickupLat()
                                    : currentStop.lat(),

                            currentStop == null
                                    ? order.getPickupLng()
                                    : currentStop.lng(),

                            riderPosition.online(),

                            riderPosition.lastSeen()
                    );
        }

        // Freeze rider at customer until OTP confirmation.

        if (arrived && riderPosition != null) {

            riderPosition =
                    new TrackingResponse.Location(

                            order.getDeliveryLat(),

                            order.getDeliveryLng(),

                            riderPosition.online(),

                            riderPosition.lastSeen()
                    );
        }

        List<TrackingResponse.PickupStop> stops =
                timeline.stream()

                        .map(this::toResponseStop)

                        .toList();

        int completed =
                timeline.size() - remainingStops.size();

        String phase =
                resolvePhase(
                        order,
                        arrived,
                        waiting,
                        currentStop,
                        location
                );

        return new TrackingResponse(

                order.getId(),

                order.getStatus(),

                order.getPaymentStatus(),

                order.getRiderId(),

                riderPosition,

                new TrackingResponse.LocationPoint(
                        order.getPickupLat(),
                        order.getPickupLng()
                ),

                new TrackingResponse.LocationPoint(
                        order.getDeliveryLat(),
                        order.getDeliveryLng()
                ),

                eta.minutes(),

                eta.seconds(),

                eta.distanceKm(),

                eta.estimatedDeliveryAt(),

                eta.source(),

                order.getPreparationDueAt(),

                order.getUpdatedAt(),

                now,

                order.getRestaurantId(),

                metadata.restaurantName(),

                metadata.riderName(),

                metadata.arrivedAt(),

                metadata.verifiedAt(),

                timeline.size() > 1,

                stops,

                currentStop != null
                        ? currentStop.restaurantName()
                        : metadata.restaurantName(),

                currentStop == null
                        ? null
                        : currentStop.stopNo(),

                timeline.size(),

                completed,

                phase,

                waiting,

                pickupWaitUntil
        );
    }

    // ==========================================
    // ETA CALCULATION
    // ==========================================

    private EtaService.EtaEstimate calculateEta(
            Order order,
            Optional<RiderLocation> location,
            List<PickupTimelineService.TimelineStop> timeline,
            List<PickupTimelineService.TimelineStop> remainingStops,
            TrackingMetadata metadata,
            boolean simulated,
            boolean arrived,
            boolean waiting,
            Instant pickupWaitUntil,
            Instant now
    ) {

        if (order.getStatus() == OrderStatus.DELIVERED) {

            return new EtaService.EtaEstimate(
                    0L,
                    0,
                    0.0,
                    order.getDeliveredAt(),
                    "DELIVERED"
            );
        }

        if (arrived) {

            return new EtaService.EtaEstimate(
                    0L,
                    0,
                    0.0,
                    null,
                    "AWAITING_CONFIRMATION"
            );
        }

        boolean travelling =
                order.getStatus() == OrderStatus.READY
                        || order.getStatus() == OrderStatus.PICKED_UP;

        if (!travelling) {

            return etaService.calculate(
                    order,
                    location,
                    now
            );
        }

        if (timeline.isEmpty() && !simulated) {

            // Preserve standard evaluation ETA logic.

            return etaService.calculate(
                    order,
                    location,
                    now
            );
        }

        if (order.getRiderId() == null
                || location.isEmpty()
                || !location.get().online()) {

            return etaService.calculate(
                    order,
                    location,
                    now
            );
        }

        RiderLocation rider =
                location.get();

        double fromLat = rider.lat();

        double fromLng = rider.lng();

        double remainingDistance = 0.0;

        double travelTime = 0.0;

        long totalWaiting = 0L;

        long activeWait =
                pickupWaitUntil == null

                        ? 0L

                        : Math.max(
                                0L,
                                (long) Math.ceil(
                                        Duration.between(
                                                now,
                                                pickupWaitUntil
                                        ).toMillis() / 1000.0
                                )
                        );

        // ======================================
        // MULTIPLE RESTAURANT PICKUP ROUTE
        // ======================================

        if (!remainingStops.isEmpty()
                && order.getStatus() == OrderStatus.READY) {

            for (int index = 0;
                 index < remainingStops.size();
                 index++) {

                var stop =
                        remainingStops.get(index);

                boolean current =
                        index == 0;

                double distance =
                        current && waiting

                                ? 0.0

                                : GeoDistanceUtil.distanceInKm(
                                        fromLat,
                                        fromLng,
                                        stop.lat(),
                                        stop.lng()
                                );

                remainingDistance += distance;

                travelTime += estimateLeg(
                        distance,
                        metadata.speedKmh(),
                        simulated,
                        true,
                        current && stop.stopNo() == 1,
                        order.getAssignedAt(),
                        now
                );

                if (simulated) {

                    totalWaiting += current && waiting

                            ? activeWait

                            : SimulationPickupWaitService
                                .PICKUP_WAIT_SECONDS;
                }

                fromLat = stop.lat();

                fromLng = stop.lng();
            }

        } else if (timeline.isEmpty()
                && order.getStatus() == OrderStatus.READY) {

            // Legacy single-restaurant pickup.

            double pickupDistance =
                    waiting

                            ? 0.0

                            : GeoDistanceUtil.distanceInKm(
                                    fromLat,
                                    fromLng,
                                    order.getPickupLat(),
                                    order.getPickupLng()
                            );

            remainingDistance += pickupDistance;

            travelTime += estimateLeg(
                    pickupDistance,
                    metadata.speedKmh(),
                    simulated,
                    true,
                    true,
                    order.getAssignedAt(),
                    now
            );

            if (simulated) {

                totalWaiting += waiting

                        ? activeWait

                        : SimulationPickupWaitService
                            .PICKUP_WAIT_SECONDS;
            }

            fromLat = order.getPickupLat();

            fromLng = order.getPickupLng();
        }

        // ======================================
        // CUSTOMER DELIVERY LEG
        // ======================================

        double destinationDistance =
                GeoDistanceUtil.distanceInKm(
                        fromLat,
                        fromLng,
                        order.getDeliveryLat(),
                        order.getDeliveryLng()
                );

        remainingDistance += destinationDistance;

        travelTime += estimateLeg(
                destinationDistance,
                metadata.speedKmh(),
                simulated,
                false,
                false,
                null,
                now
        );

        long seconds =
                Math.max(
                        0L,
                        (long) Math.ceil(travelTime)
                                + totalWaiting
                );

        double roadDistance =
                Math.round(
                        remainingDistance * ROAD_FACTOR * 1000.0
                ) / 1000.0;

        String source =
                waiting

                        ? "PICKUP_WAITING"

                        : order.getStatus() == OrderStatus.READY

                            ? "LIVE_PICKUP_ESTIMATE"

                            : "LIVE_DELIVERY_ESTIMATE";

        return new EtaService.EtaEstimate(

                seconds,

                (int) Math.ceil(seconds / 60.0),

                roadDistance,

                now.plusSeconds(seconds),

                source
        );
    }

    // ==========================================
    // ADAPTIVE JOURNEY TIME ESTIMATION
    // ==========================================

    private double estimateLeg(
            double distanceKm,
            double speedKmh,
            boolean simulated,
            boolean pickupLeg,
            boolean initialPickup,
            Instant assignedAt,
            Instant now
    ) {

        if (distanceKm <= 0.0) {

            return 0.0;
        }

        if (!simulated) {

            return distanceKm
                    * ROAD_FACTOR
                    * 3600.0
                    / NORMAL_SPEED_KMH;
        }

        /*
         * Estimate travel across multiple short segments
         * to account for gradual deceleration.
         */

        int segments =
                Math.max(
                        1,
                        Math.min(
                                100,
                                (int) Math.ceil(
                                        distanceKm / 0.05
                                )
                        )
                );

        double segmentLength =
                distanceKm / segments;

        double totalSeconds = 0.0;

        for (int index = 0;
             index < segments;
             index++) {

            double remaining =
                    distanceKm
                            - (index + 0.5) * segmentLength;

            double speed =
                    pickupLeg

                            ? AdaptiveRiderSpeed.pickupSpeed(
                                    remaining,
                                    speedKmh,
                                    1.0,
                                    initialPickup,
                                    assignedAt,
                                    now.plusSeconds(
                                            (long) totalSeconds
                                    )
                            )

                            : AdaptiveRiderSpeed.deliverySpeed(
                                    remaining,
                                    speedKmh,
                                    1.0
                            );

            totalSeconds +=
                    segmentLength * 3600.0
                            / Math.max(1.0, speed);
        }

        return totalSeconds;
    }

    // ==========================================
    // CONVERT PICKUP TIMELINE TO API RESPONSE
    // ==========================================

    private TrackingResponse.PickupStop toResponseStop(
            PickupTimelineService.TimelineStop stop
    ) {

        List<TrackingResponse.PickupItem> items =
                stop.items().stream()

                        .map(item ->
                                new TrackingResponse.PickupItem(
                                        item.menuItemId(),
                                        item.name(),
                                        item.quantity()
                                )
                        )

                        .toList();

        return new TrackingResponse.PickupStop(

                stop.stopNo(),

                stop.restaurantId(),

                stop.restaurantName(),

                stop.lat(),

                stop.lng(),

                stop.status(),

                stop.readyAt(),

                stop.collectedAt(),

                stop.distanceFromPreviousKm(),

                stop.arrivedAt(),

                stop.pickupDueAt(),

                items
        );
    }

    // ==========================================
    // DELIVERY PHASE
    // ==========================================

    private String resolvePhase(
            Order order,
            boolean arrived,
            boolean waiting,
            PickupTimelineService.TimelineStop currentStop,
            Optional<RiderLocation> location
    ) {

        if (order.getStatus() == OrderStatus.DELIVERED) {

            return "DELIVERED";
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {

            return "CANCELLED";
        }

        if (arrived) {

            return "AWAITING_CONFIRMATION";
        }

        if (waiting) {

            return "WAITING_FOR_PICKUP";
        }

        if (order.getStatus() == OrderStatus.PLACED) {

            return "PLACED";
        }

        if (order.getStatus() == OrderStatus.ACCEPTED) {

            return "PREPARING";
        }

        if (order.getRiderId() == null) {

            return "WAITING_FOR_RIDER";
        }

        if (location.isEmpty()
                || !location.get().online()) {

            return "WAITING_FOR_RIDER_LOCATION";
        }

        if (currentStop != null
                || order.getStatus() == OrderStatus.READY) {

            return "MOVING_TO_PICKUP";
        }

        return "MOVING_TO_CUSTOMER";
    }

    // ==========================================
    // TRACKING METADATA
    // ==========================================

    private TrackingMetadata loadMetadata(UUID orderId) {

        if (jdbc == null) {

            return TrackingMetadata.empty();
        }

        return jdbc.query(
                """
                SELECT

                    restaurant.name AS restaurant_name,

                    rider.name AS rider_name,

                    dc.arrived_at,

                    dc.verified_at,

                    COALESCE(s.enabled, FALSE) AS simulated,

                    COALESCE(s.speed_kmh, 25.0) AS speed_kmh,

                    w.arrived_at AS pickup_arrived_at,

                    COALESCE(w.stop_no, 0) AS wait_stop_number

                FROM orders o

                LEFT JOIN users restaurant
                    ON restaurant.id = o.restaurant_id

                LEFT JOIN users rider
                    ON rider.id = o.rider_id

                LEFT JOIN delivery_confirmations dc

                    ON dc.order_id = o.id

                    AND dc.rider_id = o.rider_id

                LEFT JOIN simulated_riders s
                    ON s.rider_id = o.rider_id

                LEFT JOIN simulation_pickup_waits w

                    ON w.rider_id = o.rider_id

                    AND w.order_id = o.id

                WHERE o.id = ?
                """,

                (rs, rowNum) -> new TrackingMetadata(

                        rs.getString("restaurant_name"),

                        rs.getString("rider_name"),

                        toInstant(
                                rs.getObject(
                                        "arrived_at",
                                        OffsetDateTime.class
                                )
                        ),

                        toInstant(
                                rs.getObject(
                                        "verified_at",
                                        OffsetDateTime.class
                                )
                        ),

                        rs.getBoolean("simulated"),

                        rs.getDouble("speed_kmh"),

                        toInstant(
                                rs.getObject(
                                        "pickup_arrived_at",
                                        OffsetDateTime.class
                                )
                        ),

                        rs.getInt("wait_stop_number")
                ),

                orderId

        ).stream().findFirst()
                .orElseGet(TrackingMetadata::empty);
    }

    private Instant toInstant(OffsetDateTime value) {

        return value == null
                ? null
                : value.toInstant();
    }

    private record TrackingMetadata(

            String restaurantName,

            String riderName,

            Instant arrivedAt,

            Instant verifiedAt,

            boolean simulated,

            double speedKmh,

            Instant pickupArrivedAt,

            int waitStopNumber

    ) {

        static TrackingMetadata empty() {

            return new TrackingMetadata(

                    null,

                    null,

                    null,

                    null,

                    false,

                    25.0,

                    null,

                    0
            );
        }
    }
}