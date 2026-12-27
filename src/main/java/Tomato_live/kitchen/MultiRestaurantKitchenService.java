package Tomato_live.kitchen;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import Tomato_live.order.OrderPickupRouteService;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MultiRestaurantKitchenService {

    private final JdbcTemplate jdbc;

    private final OrderPickupRouteService routeService;

    private final NotificationService notificationService;


    public MultiRestaurantKitchenService(

            JdbcTemplate jdbc,

            OrderPickupRouteService routeService,

            NotificationService notificationService

    ) {

        this.jdbc = jdbc;

        this.routeService = routeService;

        this.notificationService =
                notificationService;
    }


    // ==========================================
    // PROCESS AUTOMATIC RESTAURANTS
    // ==========================================

    /**
     * Lightweight check for pending automatic restaurant-stop work.
     */
    public boolean hasDueKitchenWork() {

        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM orders o
                    WHERE o.status IN ('PLACED', 'ACCEPTED')
                      AND o.payment_status = 'SUCCEEDED'
                      AND EXISTS (
                          SELECT 1
                          FROM order_pickup_stops s
                          WHERE s.order_id = o.id
                            AND s.auto_managed = TRUE
                            AND s.ready_at IS NULL
                            AND (
                                s.accepted_at IS NULL
                                OR s.accepted_at
                                   + (
                                       s.preparation_seconds
                                       * INTERVAL '1 second'
                                   ) <= clock_timestamp()
                            )
                      )
                )
                """, Boolean.class));
    }

    @Transactional
    public int processAutomaticOrders(

            int batchSize

    ) {

        int limit =

                Math.max(

                        1,

                        Math.min(batchSize, 200)
                );

        List<KitchenOrder> orders = jdbc.query(

                """
                SELECT

                    o.id,

                    o.customer_id,

                    o.status,

                    o.payment_status

                FROM orders o

                WHERE o.status IN (

                    'PLACED',

                    'ACCEPTED'
                )

                  AND o.payment_status = 'SUCCEEDED'

                  AND EXISTS (

                    SELECT 1

                    FROM order_pickup_stops s

                    JOIN restaurant_profiles r

                        ON r.user_id = s.restaurant_id

                    JOIN users u

                        ON u.id = s.restaurant_id

                    WHERE s.order_id = o.id

                      AND s.auto_managed = TRUE

                      AND r.auto_managed = TRUE

                      AND u.enabled = TRUE

                      AND s.ready_at IS NULL

                      AND (

                        s.accepted_at IS NULL

                        OR

                        s.accepted_at

                            + (

                                s.preparation_seconds

                                * INTERVAL '1 second'

                            ) <= clock_timestamp()
                      )
                  )

                ORDER BY

                    o.created_at,

                    o.id

                LIMIT ?

                FOR UPDATE OF o SKIP LOCKED
                """,

                (rs, rowNum) ->

                        new KitchenOrder(

                                rs.getObject(

                                        "id",

                                        UUID.class
                                ),

                                rs.getObject(

                                        "customer_id",

                                        UUID.class
                                ),

                                rs.getString("status"),

                                rs.getString("payment_status")
                        ),

                limit
        );

        int processed = 0;

        for (KitchenOrder order : orders) {

            int accepted =

                    acceptAutomaticStops(

                            order.orderId()
                    );

            int ready =

                    completeAutomaticStops(

                            order.orderId()
                    );

            synchronizeParentOrder(

                    order.orderId(),

                    order.customerId()
            );

            processed += accepted + ready;
        }

        return processed;
    }


    // ==========================================
    // AUTOMATIC RESTAURANT ACCEPTANCE
    // ==========================================

    private int acceptAutomaticStops(

            UUID orderId

    ) {

        return jdbc.update(

                """
                UPDATE order_pickup_stops s

                SET accepted_at =
                    clock_timestamp()

                FROM restaurant_profiles r,

                     users u

                WHERE s.order_id = ?

                  AND s.restaurant_id = r.user_id

                  AND s.restaurant_id = u.id

                  AND s.auto_managed = TRUE

                  AND r.auto_managed = TRUE

                  AND u.enabled = TRUE

                  AND s.accepted_at IS NULL

                  AND s.ready_at IS NULL
                """,

                orderId
        );
    }


    // ==========================================
    // COMPLETE RESTAURANT PREPARATION
    // ==========================================

    private int completeAutomaticStops(

            UUID orderId

    ) {

        return jdbc.update(

                """
                UPDATE order_pickup_stops s

                SET ready_at =
                    clock_timestamp()

                FROM restaurant_profiles r,

                     users u

                WHERE s.order_id = ?

                  AND s.restaurant_id = r.user_id

                  AND s.restaurant_id = u.id

                  AND s.auto_managed = TRUE

                  AND r.auto_managed = TRUE

                  AND u.enabled = TRUE

                  AND s.accepted_at IS NOT NULL

                  AND s.ready_at IS NULL

                  AND

                    s.accepted_at

                    + (

                        s.preparation_seconds

                        * INTERVAL '1 second'

                    ) <= clock_timestamp()
                """,

                orderId
        );
    }


    // ==========================================
    // MANUAL RESTAURANT ACCEPTANCE
    // ==========================================

    @Transactional
    public PickupUpdate acceptRestaurantOrder(

            UUID orderId,

            UUID restaurantId

    ) {

        KitchenOrder order =
                lockOrder(orderId);

        var stop =

                requireRestaurantStop(

                        orderId,

                        restaurantId
                );

        validatePayment(order);

        if (stop.acceptedAt() == null) {

            validateKitchenState(order);

            routeService.markKitchenAccepted(

                    orderId,

                    restaurantId
            );
        }

        synchronizeParentOrder(

                orderId,

                order.customerId()
        );

        return buildPickupUpdate(

                orderId,

                restaurantId
        );
    }


    // ==========================================
    // MANUAL RESTAURANT FOOD READY
    // ==========================================

    @Transactional
    public PickupUpdate markRestaurantReady(

            UUID orderId,

            UUID restaurantId

    ) {

        KitchenOrder order =
                lockOrder(orderId);

        var stop =

                requireRestaurantStop(

                        orderId,

                        restaurantId
                );

        validatePayment(order);

        if (stop.readyAt() == null) {

            validateKitchenState(order);

            if (stop.acceptedAt() == null) {

                throw conflict(

                        "Restaurant must accept the order first"
                );
            }

            routeService.markKitchenReady(

                    orderId,

                    restaurantId
            );
        }

        synchronizeParentOrder(

                orderId,

                order.customerId()
        );

        return buildPickupUpdate(

                orderId,

                restaurantId
        );
    }


    // ==========================================
    // SYNCHRONIZE COMPLETE CUSTOMER ORDER
    //
    // Parent order remains PLACED until every
    // restaurant accepts its pickup.
    //
    // Parent order becomes READY only after
    // every restaurant finishes preparation.
    // ==========================================

    private void synchronizeParentOrder(

            UUID orderId,

            UUID customerId

    ) {


        // ======================================
        // ALL RESTAURANTS ACCEPTED
        // ======================================

        int accepted = jdbc.update(

                """
                UPDATE orders o

                SET status = 'ACCEPTED',

                    accepted_at =
                        clock_timestamp(),

                    preparation_due_at = (

                        SELECT GREATEST(

                            MAX(

                                s.accepted_at

                                + (

                                    s.preparation_seconds

                                    * INTERVAL '1 second'
                                )
                            ),

                            clock_timestamp()
                        )

                        FROM order_pickup_stops s

                        WHERE s.order_id = o.id
                    ),

                    updated_at =
                        clock_timestamp(),

                    version = version + 1

                WHERE o.id = ?

                  AND o.status = 'PLACED'

                  AND o.payment_status = 'SUCCEEDED'

                  AND EXISTS (

                    SELECT 1

                    FROM order_pickup_stops s

                    WHERE s.order_id = o.id
                  )

                  AND NOT EXISTS (

                    SELECT 1

                    FROM order_pickup_stops s

                    WHERE s.order_id = o.id

                      AND s.accepted_at IS NULL
                  )
                """,

                orderId
        );

        if (accepted == 1) {

            notificationService.createNotification(

                    customerId,

                    NotificationType.RESTAURANT_ACCEPTED,

                    "Restaurants accepted your order",

                    "Your food is being prepared.",

                    orderId,

                    "RESTAURANT_ACCEPTED:" + orderId
            );
        }


        // ======================================
        // ALL RESTAURANTS READY
        // ======================================

        int ready = jdbc.update(

                """
                UPDATE orders o

                SET status = 'READY',

                    ready_at =
                        clock_timestamp(),

                    updated_at =
                        clock_timestamp(),

                    version = version + 1

                WHERE o.id = ?

                  AND o.status = 'ACCEPTED'

                  AND o.payment_status = 'SUCCEEDED'

                  AND EXISTS (

                    SELECT 1

                    FROM order_pickup_stops s

                    WHERE s.order_id = o.id
                  )

                  AND NOT EXISTS (

                    SELECT 1

                    FROM order_pickup_stops s

                    WHERE s.order_id = o.id

                      AND s.ready_at IS NULL
                  )
                """,

                orderId
        );

        if (ready != 1) {

            return;
        }


        // ======================================
        // CREATE SINGLE DISPATCH JOB
        // ======================================

        jdbc.update(

                """
                INSERT INTO dispatch_jobs (

                    order_id,

                    created_at,

                    next_attempt_at,

                    attempt_count
                )

                VALUES (

                    ?,

                    clock_timestamp(),

                    clock_timestamp(),

                    0
                )

                ON CONFLICT (order_id)

                DO NOTHING
                """,

                orderId
        );


        notificationService.createNotification(

                customerId,

                NotificationType.FOOD_READY,

                "All your food is ready",

                "We are finding a nearby delivery partner.",

                orderId,

                "FOOD_READY:" + orderId
        );
    }


    // ==========================================
    // RESTAURANT PICKUP WORKSPACE
    // ==========================================

    @Transactional(readOnly = true)
    public List<KitchenPickupView> getRestaurantPickups(

            UUID restaurantId,

            int page,

            int size

    ) {

        if (page < 0

                || size < 1

                || size > 100) {

            throw badRequest(

                    "Invalid pagination"
            );
        }

        long offset =

                (long) page * size;

        List<PickupRow> rows = jdbc.query(

                """
                SELECT

                    s.order_id,

                    s.stop_no,

                    s.restaurant_name,

                    s.auto_managed,

                    s.preparation_seconds,

                    s.accepted_at,

                    s.ready_at,

                    s.collected_at,

                    o.status AS order_status,

                    o.created_at

                FROM order_pickup_stops s

                JOIN orders o

                    ON o.id = s.order_id

                WHERE s.restaurant_id = ?

                  AND o.payment_status = 'SUCCEEDED'

                  AND o.status IN (

                    'PLACED',

                    'ACCEPTED',

                    'READY',

                    'PICKED_UP'
                  )

                ORDER BY

                    o.created_at DESC,

                    o.id

                LIMIT ?

                OFFSET ?
                """,

                (rs, rowNum) ->

                        new PickupRow(

                                rs.getObject(

                                        "order_id",

                                        UUID.class
                                ),

                                rs.getInt("stop_no"),

                                rs.getString("restaurant_name"),

                                rs.getBoolean("auto_managed"),

                                rs.getInt("preparation_seconds"),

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

                                rs.getString("order_status"),

                                instant(

                                        rs.getObject(

                                                "created_at",

                                                OffsetDateTime.class
                                        )
                                )
                        ),

                restaurantId,

                size,

                offset
        );

        return rows.stream()

                .map(row ->

                        new KitchenPickupView(

                                row.orderId(),

                                row.stopNo(),

                                row.restaurantName(),

                                row.autoManaged(),

                                row.preparationSeconds(),

                                row.acceptedAt(),

                                row.readyAt(),

                                row.collectedAt(),

                                pickupStatus(row),

                                row.orderStatus(),

                                row.createdAt(),

                                getPickupItems(

                                        row.orderId(),

                                        row.stopNo()
                                )
                        )
                )

                .toList();
    }


    // ==========================================
    // GET FOOD ITEMS FOR RESTAURANT
    // ==========================================

    private List<Map<String, Object>>
    getPickupItems(

            UUID orderId,

            int stopNo

    ) {

        return jdbc.queryForList(

                """
                SELECT

                    oi.menu_item_id,

                    oi.item_name AS name,

                    oi.quantity,

                    oi.unit_price,

                    oi.subtotal

                FROM order_pickup_items pi

                JOIN order_items oi

                    ON oi.order_id = pi.order_id

                   AND oi.menu_item_id = pi.menu_item_id

                WHERE pi.order_id = ?

                  AND pi.stop_no = ?

                ORDER BY oi.item_name
                """,

                orderId,

                stopNo
        );
    }


    // ==========================================
    // PICKUP STATUS
    // ==========================================

    private String pickupStatus(

            PickupRow row

    ) {

        if (row.collectedAt() != null) {

            return "COLLECTED";
        }

        if (row.readyAt() != null) {

            return "READY";
        }

        if (row.acceptedAt() != null) {

            return "PREPARING";
        }

        return "PENDING";
    }


    // ==========================================
    // BUILD STATUS UPDATE RESPONSE
    // ==========================================

    private PickupUpdate buildPickupUpdate(

            UUID orderId,

            UUID restaurantId

    ) {

        var stop =

                requireRestaurantStop(

                        orderId,

                        restaurantId
                );

        String orderStatus = jdbc.queryForObject(

                """
                SELECT status

                FROM orders

                WHERE id = ?
                """,

                String.class,

                orderId
        );

        return new PickupUpdate(

                orderId,

                stop.stopNo(),

                stop.restaurantId(),

                stop.pickupStatus(),

                orderStatus,

                stop.acceptedAt(),

                stop.readyAt()
        );
    }


    // ==========================================
    // VALIDATE RESTAURANT OWNERSHIP
    // ==========================================

    private OrderPickupRouteService.PickupStop
    requireRestaurantStop(

            UUID orderId,

            UUID restaurantId

    ) {

        return routeService.getStops(orderId)

                .stream()

                .filter(

                        stop ->

                                restaurantId.equals(

                                        stop.restaurantId()
                                )
                )

                .findFirst()

                .orElseThrow(

                        () -> new ResponseStatusException(

                                HttpStatus.FORBIDDEN,

                                "Restaurant is not part of this order"
                        )
                );
    }


    // ==========================================
    // LOCK PARENT ORDER
    // ==========================================

    private KitchenOrder lockOrder(

            UUID orderId

    ) {

        return jdbc.query(

                """
                SELECT

                    id,

                    customer_id,

                    status,

                    payment_status

                FROM orders

                WHERE id = ?

                FOR UPDATE
                """,

                (rs, rowNum) ->

                        new KitchenOrder(

                                rs.getObject(

                                        "id",

                                        UUID.class
                                ),

                                rs.getObject(

                                        "customer_id",

                                        UUID.class
                                ),

                                rs.getString("status"),

                                rs.getString("payment_status")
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


    // ==========================================
    // VALIDATION
    // ==========================================

    private void validatePayment(

            KitchenOrder order

    ) {

        if (!"SUCCEEDED".equals(

                order.paymentStatus()

        )) {

            throw conflict(

                    "Order payment must succeed first"
            );
        }
    }


    private void validateKitchenState(

            KitchenOrder order

    ) {

        if (!"PLACED".equals(order.status())

                && !"ACCEPTED".equals(order.status())) {

            throw conflict(

                    "Order is no longer awaiting preparation"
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


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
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
    // DATA MODELS
    // ==========================================

    private record KitchenOrder(

            UUID orderId,

            UUID customerId,

            String status,

            String paymentStatus

    ) {}


    private record PickupRow(

            UUID orderId,

            int stopNo,

            String restaurantName,

            boolean autoManaged,

            int preparationSeconds,

            Instant acceptedAt,

            Instant readyAt,

            Instant collectedAt,

            String orderStatus,

            Instant createdAt

    ) {}


    public record PickupUpdate(

            UUID orderId,

            int stopNo,

            UUID restaurantId,

            String pickupStatus,

            String orderStatus,

            Instant acceptedAt,

            Instant readyAt

    ) {}


    public record KitchenPickupView(

            UUID orderId,

            int stopNo,

            String restaurantName,

            boolean autoManaged,

            int preparationSeconds,

            Instant acceptedAt,

            Instant readyAt,

            Instant collectedAt,

            String pickupStatus,

            String orderStatus,

            Instant createdAt,

            List<Map<String, Object>> items

    ) {}
}