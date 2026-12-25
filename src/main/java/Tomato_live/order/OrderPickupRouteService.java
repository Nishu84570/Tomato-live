package Tomato_live.order;

import Tomato_live.restaurant.MultiRestaurantPlanner;
import Tomato_live.restaurant.PickupPlan;

import Tomato_live.rider.RiderLocationService;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class OrderPickupRouteService {

    private static final double PICKUP_RADIUS_KM = 0.075;

    private final JdbcTemplate jdbc;

    private final RiderLocationService locationService;

    public OrderPickupRouteService(

            JdbcTemplate jdbc,

            RiderLocationService locationService

    ) {

        this.jdbc = jdbc;

        this.locationService = locationService;
    }


    // ==========================================
    // ROW MAPPER
    // ==========================================

    private static final RowMapper<PickupStop> STOP_MAPPER =

            (rs, rowNum) -> new PickupStop(

                    rs.getObject(
                            "order_id",
                            UUID.class
                    ),

                    rs.getInt("stop_no"),

                    rs.getObject(
                            "restaurant_id",
                            UUID.class
                    ),

                    rs.getString("restaurant_name"),

                    rs.getDouble("pickup_lat"),

                    rs.getDouble("pickup_lng"),

                    rs.getInt("preparation_seconds"),

                    rs.getBoolean("auto_managed"),

                    instant(

                            rs.getObject(

                                    "accepted_at",

                                    OffsetDateTime.class
                            )
                    ),

                    instant(

                            rs.getObject(

                                    "ready_at",

                                    OffsetDateTime.class
                            )
                    ),

                    instant(

                            rs.getObject(

                                    "collected_at",

                                    OffsetDateTime.class
                            )
                    ),

                    rs.getObject(

                            "collected_by",

                            UUID.class
                    )
            );


    // ==========================================
    // SAVE CONFIRMED ROUTE
    //
    // Called after order and order item snapshots
    // are inserted in the same transaction.
    // ==========================================

    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public void saveRoute(

            UUID orderId,

            PickupPlan plan

    ) {

        OrderState order =
                lockOrder(orderId);

        if (!"PLACED".equals(order.status())) {

            throw conflict(
                    "Pickup route can only be created for placed orders"
            );
        }

        if (!plan.firstStop()

                .restaurantId()

                .equals(order.restaurantId())

                || plan.total()

                        .compareTo(order.total()) != 0) {

            throw conflict(
                    "Pickup route does not match the order"
            );
        }

        if (!getStops(orderId).isEmpty()) {

            throw conflict(
                    "Pickup route already exists"
            );
        }

        Integer snapshotCount = jdbc.queryForObject(

                """
                SELECT COUNT(*)
                FROM order_items
                WHERE order_id = ?
                """,

                Integer.class,

                orderId
        );

        if (snapshotCount == null

                || snapshotCount != plan.items().size()) {

            throw conflict(
                    "Pickup plan does not match order items"
            );
        }

        int expectedStopNo = 1;

        for (PickupPlan.Stop stop : plan.stops()) {

            if (stop.stopNo() != expectedStopNo++) {

                throw conflict(
                        "Invalid pickup stop sequence"
                );
            }

            jdbc.update(

                    """
                    INSERT INTO order_pickup_stops (

                        order_id,

                        stop_no,

                        restaurant_id,

                        restaurant_name,

                        pickup_lat,

                        pickup_lng,

                        preparation_seconds,

                        auto_managed
                    )

                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,

                    orderId,

                    stop.stopNo(),

                    stop.restaurantId(),

                    stop.restaurantName(),

                    stop.pickupLat(),

                    stop.pickupLng(),

                    stop.preparationSeconds(),

                    stop.autoManaged()
            );

            for (PickupPlan.Item item : stop.items()) {

                int inserted = jdbc.update(

                        """
                        INSERT INTO order_pickup_items (

                            order_id,

                            stop_no,

                            menu_item_id
                        )

                        SELECT

                            oi.order_id,

                            ?,

                            oi.menu_item_id

                        FROM order_items oi

                        JOIN menu_items m
                            ON m.id = oi.menu_item_id

                        WHERE oi.order_id = ?

                          AND oi.menu_item_id = ?

                          AND m.restaurant_id = ?

                          AND oi.quantity = ?

                          AND oi.unit_price = ?

                          AND oi.subtotal = ?
                        """,

                        stop.stopNo(),

                        orderId,

                        item.menuItemId(),

                        stop.restaurantId(),

                        item.quantity(),

                        item.unitPrice(),

                        item.subtotal()
                );

                if (inserted != 1) {

                    throw conflict(
                            "Restaurant pickup item does not match the order"
                    );
                }
            }
        }
    }


    // ==========================================
    // READ PICKUP ROUTE
    // ==========================================

    @Transactional(readOnly = true)
    public List<PickupStop> getStops(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT *

                FROM order_pickup_stops

                WHERE order_id = ?

                ORDER BY stop_no
                """,

                STOP_MAPPER,

                orderId
        );
    }


    @Transactional(readOnly = true)
    public boolean hasPickupRoute(

            UUID orderId

    ) {

        Boolean exists = jdbc.queryForObject(

                """
                SELECT EXISTS (

                    SELECT 1

                    FROM order_pickup_stops

                    WHERE order_id = ?
                )
                """,

                Boolean.class,

                orderId
        );

        return Boolean.TRUE.equals(exists);
    }


    @Transactional(readOnly = true)
    public Optional<PickupStop> getNextStop(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT *

                FROM order_pickup_stops

                WHERE order_id = ?

                  AND collected_at IS NULL

                ORDER BY stop_no

                LIMIT 1
                """,

                STOP_MAPPER,

                orderId

        ).stream().findFirst();
    }


    @Transactional(readOnly = true)
    public boolean allAccepted(

            UUID orderId

    ) {

        List<PickupStop> stops =
                getStops(orderId);

        return !stops.isEmpty()

                && stops.stream()

                .allMatch(

                        stop ->
                                stop.acceptedAt() != null
                );
    }


    @Transactional(readOnly = true)
    public boolean allReady(

            UUID orderId

    ) {

        List<PickupStop> stops =
                getStops(orderId);

        return !stops.isEmpty()

                && stops.stream()

                .allMatch(

                        stop ->
                                stop.readyAt() != null
                );
    }


    @Transactional(readOnly = true)
    public boolean allCollected(

            UUID orderId

    ) {

        List<PickupStop> stops =
                getStops(orderId);

        return !stops.isEmpty()

                && stops.stream()

                .allMatch(PickupStop::collected);
    }


    // ==========================================
    // ACCEPT INDIVIDUAL RESTAURANT PICKUP
    // ==========================================

    @Transactional
    public boolean markKitchenAccepted(

            UUID orderId,

            UUID restaurantId

    ) {

        OrderState order =
                lockOrder(orderId);

        validateKitchenState(order);

        PickupStop stop = findRestaurantStop(

                orderId,

                restaurantId
        );

        if (stop.acceptedAt() != null) {

            return false;
        }

        return jdbc.update(

                """
                UPDATE order_pickup_stops

                SET accepted_at = clock_timestamp()

                WHERE order_id = ?

                  AND restaurant_id = ?

                  AND accepted_at IS NULL
                """,

                orderId,

                restaurantId

        ) == 1;
    }


    // ==========================================
    // MARK RESTAURANT FOOD READY
    // ==========================================

    @Transactional
    public boolean markKitchenReady(

            UUID orderId,

            UUID restaurantId

    ) {

        OrderState order =
                lockOrder(orderId);

        validateKitchenState(order);

        PickupStop stop = findRestaurantStop(

                orderId,

                restaurantId
        );

        if (stop.acceptedAt() == null) {

            throw conflict(

                    "Restaurant must accept the order before marking it ready"
            );
        }

        if (stop.readyAt() != null) {

            return false;
        }

        return jdbc.update(

                """
                UPDATE order_pickup_stops

                SET ready_at = clock_timestamp()

                WHERE order_id = ?

                  AND restaurant_id = ?

                  AND accepted_at IS NOT NULL

                  AND ready_at IS NULL
                """,

                orderId,

                restaurantId

        ) == 1;
    }


    // ==========================================
    // RECORD RIDER PICKUP
    //
    // Validate rider ownership, pickup sequence,
    // restaurant readiness and GPS proximity.
    // ==========================================

    @Transactional
    public boolean collectStop(

            UUID orderId,

            UUID riderId,

            int stopNo

    ) {

        OrderState order =
                lockOrder(orderId);

        if (riderId == null

                || !Objects.equals(

                        order.riderId(),

                        riderId
                )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Rider is not assigned to this order"
            );
        }

        PickupStop requestedStop =

                getStops(orderId)

                        .stream()

                        .filter(

                                stop ->
                                        stop.stopNo() == stopNo
                        )

                        .findFirst()

                        .orElseThrow(

                                () -> new ResponseStatusException(

                                        HttpStatus.NOT_FOUND,

                                        "Pickup stop not found"
                                )
                        );

        if (requestedStop.collected()) {

            return false;
        }

        if (!"READY".equals(order.status())

                || !"SUCCEEDED".equals(
                        order.paymentStatus()
                )) {

            throw conflict(
                    "Order is not ready for pickup"
            );
        }

        PickupStop nextStop =

                getNextStop(orderId)

                        .orElseThrow(

                                () -> conflict(
                                        "All pickups are already completed"
                                )
                        );

        if (nextStop.stopNo() != stopNo) {

            throw conflict(

                    "Complete the current restaurant pickup first"
            );
        }

        if (nextStop.readyAt() == null) {

            throw conflict(
                    "Restaurant food is not ready"
            );
        }

        RiderLocationService.RiderLocation location =

                locationService.getLocation(riderId)

                        .orElseThrow(

                                () -> conflict(

                                        "Rider location is unavailable"
                                )
                        );

        if (!location.online()) {

            throw conflict(

                    "Rider must be online to confirm pickup"
            );
        }

        double distance =

                MultiRestaurantPlanner.distanceKm(

                        location.lat(),

                        location.lng(),

                        nextStop.pickupLat(),

                        nextStop.pickupLng()
                );

        if (distance > PICKUP_RADIUS_KM) {

            throw conflict(

                    "Rider has not reached the restaurant"
            );
        }

        return jdbc.update(

                """
                UPDATE order_pickup_stops

                SET collected_at = clock_timestamp(),

                    collected_by = ?

                WHERE order_id = ?

                  AND stop_no = ?

                  AND ready_at IS NOT NULL

                  AND collected_at IS NULL
                """,

                riderId,

                orderId,

                stopNo

        ) == 1;
    }


    // ==========================================
    // FIND RESTAURANT STOP
    // ==========================================

    private PickupStop findRestaurantStop(

            UUID orderId,

            UUID restaurantId

    ) {

        return jdbc.query(

                """
                SELECT *

                FROM order_pickup_stops

                WHERE order_id = ?

                  AND restaurant_id = ?
                """,

                STOP_MAPPER,

                orderId,

                restaurantId

        ).stream()

                .findFirst()

                .orElseThrow(

                        () -> new ResponseStatusException(

                                HttpStatus.FORBIDDEN,

                                "Restaurant is not part of this order"
                        )
                );
    }


    // ==========================================
    // LOCK ORDER
    //
    // Serialize concurrent operations
    // belonging to the same delivery.
    // ==========================================

    private OrderState lockOrder(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT

                    id,

                    restaurant_id,

                    rider_id,

                    status,

                    payment_status,

                    total

                FROM orders

                WHERE id = ?

                FOR UPDATE
                """,

                (rs, rowNum) -> new OrderState(

                        rs.getObject(
                                "id",
                                UUID.class
                        ),

                        rs.getObject(
                                "restaurant_id",
                                UUID.class
                        ),

                        rs.getObject(
                                "rider_id",
                                UUID.class
                        ),

                        rs.getString("status"),

                        rs.getString("payment_status"),

                        rs.getBigDecimal("total")
                ),

                orderId

        ).stream()

                .findFirst()

                .orElseThrow(

                        () -> new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Order not found"
                        )
                );
    }


    private void validateKitchenState(

            OrderState order

    ) {

        if (!"SUCCEEDED".equals(
                order.paymentStatus()
        )) {

            throw conflict(

                    "Order payment must succeed first"
            );
        }

        if (!"PLACED".equals(order.status())

                && !"ACCEPTED".equals(order.status())) {

            throw conflict(

                    "Order is not awaiting restaurant preparation"
            );
        }
    }


    private static Instant instant(

            OffsetDateTime value

    ) {

        return value == null

                ? null

                : value.toInstant();
    }


    private ResponseStatusException conflict(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.CONFLICT,

                message
        );
    }


    // ==========================================
    // INTERNAL ORDER STATE
    // ==========================================

    private record OrderState(

            UUID id,

            UUID restaurantId,

            UUID riderId,

            String status,

            String paymentStatus,

            BigDecimal total

    ) {}


    // ==========================================
    // PICKUP STOP RESPONSE
    // ==========================================

    public record PickupStop(

            UUID orderId,

            int stopNo,

            UUID restaurantId,

            String restaurantName,

            double pickupLat,

            double pickupLng,

            int preparationSeconds,

            boolean autoManaged,

            Instant acceptedAt,

            Instant readyAt,

            Instant collectedAt,

            UUID collectedBy

    ) {

        public boolean collected() {

            return collectedAt != null;
        }

        public String pickupStatus() {

            if (collectedAt != null) {

                return "COLLECTED";
            }

            if (readyAt != null) {

                return "READY";
            }

            if (acceptedAt != null) {

                return "PREPARING";
            }

            return "PENDING";
        }
    }
}