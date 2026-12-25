package Tomato_live.tracking;

import Tomato_live.common.GeoDistanceUtil;
import Tomato_live.simulation.SimulationPickupWaitService;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PickupTimelineService {

    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private final JdbcTemplate jdbc;

    public PickupTimelineService(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }

    // ==========================================
    // LOAD COMPLETE RESTAURANT TIMELINE
    // ==========================================

    @Transactional(readOnly = true)
    public List<TimelineStop> getTimeline(UUID orderId) {

        List<StopRow> stops =
                loadStops(orderId);

        if (stops.isEmpty()) {

            return List.of();
        }

        Map<Integer, List<TimelineItem>> items =
                loadItems(orderId);

        List<TimelineStop> result =
                new ArrayList<>();

        StopRow previous = null;

        for (StopRow stop : stops) {

            Double distanceFromPrevious = null;

            if (previous != null) {

                distanceFromPrevious =
                        roundDistance(
                                GeoDistanceUtil.distanceInKm(

                                        previous.lat(),

                                        previous.lng(),

                                        stop.lat(),

                                        stop.lng()

                                ) * ROAD_DISTANCE_FACTOR
                        );
            }

            boolean collected =
                    stop.collectedAt() != null;

            boolean waiting =
                    !collected
                            && stop.arrivedAt() != null;

            Instant pickupDueAt =
                    waiting

                            ? stop.arrivedAt().plusSeconds(
                                    SimulationPickupWaitService
                                            .PICKUP_WAIT_SECONDS
                            )

                            : null;

            String status =
                    resolveStatus(
                            stop,
                            waiting
                    );

            result.add(
                    new TimelineStop(

                            stop.stopNo(),

                            stop.restaurantId(),

                            stop.restaurantName(),

                            stop.lat(),

                            stop.lng(),

                            status,

                            distanceFromPrevious,

                            stop.readyAt(),

                            stop.collectedAt(),

                            waiting
                                    ? stop.arrivedAt()
                                    : null,

                            pickupDueAt,

                            List.copyOf(
                                    items.getOrDefault(
                                            stop.stopNo(),
                                            List.of()
                                    )
                            )
                    )
            );

            previous = stop;
        }

        return List.copyOf(result);
    }

    // ==========================================
    // RESTAURANT PICKUP STOPS
    // ==========================================

    private List<StopRow> loadStops(UUID orderId) {

        return jdbc.query(
                """
                SELECT

                    p.stop_no,

                    p.restaurant_id,

                    p.restaurant_name,

                    p.pickup_lat,

                    p.pickup_lng,

                    p.accepted_at,

                    p.ready_at,

                    p.collected_at,

                    w.arrived_at AS pickup_arrived_at

                FROM order_pickup_stops p

                JOIN orders o
                    ON o.id = p.order_id

                LEFT JOIN simulation_pickup_waits w

                    ON w.order_id = p.order_id

                    AND w.stop_no = p.stop_no

                    AND w.rider_id = o.rider_id

                WHERE p.order_id = ?

                ORDER BY p.stop_no ASC
                """,

                (rs, rowNum) -> new StopRow(

                        rs.getInt("stop_no"),

                        rs.getObject(
                                "restaurant_id",
                                UUID.class
                        ),

                        rs.getString("restaurant_name"),

                        rs.getDouble("pickup_lat"),

                        rs.getDouble("pickup_lng"),

                        toInstant(
                                rs.getObject(
                                        "accepted_at",
                                        OffsetDateTime.class
                                )
                        ),

                        toInstant(
                                rs.getObject(
                                        "ready_at",
                                        OffsetDateTime.class
                                )
                        ),

                        toInstant(
                                rs.getObject(
                                        "collected_at",
                                        OffsetDateTime.class
                                )
                        ),

                        toInstant(
                                rs.getObject(
                                        "pickup_arrived_at",
                                        OffsetDateTime.class
                                )
                        )
                ),

                orderId
        );
    }

    // ==========================================
    // FOOD ITEMS ASSIGNED TO EACH RESTAURANT
    // ==========================================

    private Map<Integer, List<TimelineItem>>
    loadItems(UUID orderId) {

        Map<Integer, List<TimelineItem>> items =
                new HashMap<>();

        jdbc.query(
                """
                SELECT

                    p.stop_no,

                    i.menu_item_id,

                    i.item_name,

                    i.quantity

                FROM order_pickup_items p

                JOIN order_items i

                    ON i.order_id = p.order_id

                    AND i.menu_item_id = p.menu_item_id

                WHERE p.order_id = ?

                ORDER BY
                    p.stop_no ASC,
                    i.item_name ASC,
                    i.menu_item_id ASC
                """,

                rs -> {

                    int stopNo =
                            rs.getInt("stop_no");

                    TimelineItem item =
                            new TimelineItem(

                                    rs.getObject(
                                            "menu_item_id",
                                            UUID.class
                                    ),

                                    rs.getString(
                                            "item_name"
                                    ),

                                    rs.getInt(
                                            "quantity"
                                    )
                            );

                    items.computeIfAbsent(

                            stopNo,

                            ignored -> new ArrayList<>()

                    ).add(item);
                },

                orderId
        );

        return items;
    }

    // ==========================================
    // PICKUP STATUS
    // ==========================================

    private String resolveStatus(
            StopRow stop,
            boolean waiting
    ) {

        if (stop.collectedAt() != null) {

            return "COLLECTED";
        }

        if (waiting) {

            return "WAITING_FOR_PICKUP";
        }

        if (stop.readyAt() != null) {

            return "READY";
        }

        if (stop.acceptedAt() != null) {

            return "PREPARING";
        }

        return "PENDING";
    }

    // ==========================================
    // UTILITY METHODS
    // ==========================================

    private double roundDistance(double distanceKm) {

        return Math.round(
                Math.max(0.0, distanceKm)
                        * 1000.0
        ) / 1000.0;
    }

    private Instant toInstant(OffsetDateTime value) {

        return value == null
                ? null
                : value.toInstant();
    }

    // ==========================================
    // INTERNAL DATABASE RECORD
    // ==========================================

    private record StopRow(

            int stopNo,

            UUID restaurantId,

            String restaurantName,

            double lat,

            double lng,

            Instant acceptedAt,

            Instant readyAt,

            Instant collectedAt,

            Instant arrivedAt

    ) {
    }

    // ==========================================
    // TIMELINE ITEM RESPONSE
    // ==========================================

    public record TimelineItem(

            UUID menuItemId,

            String name,

            int quantity

    ) {
    }

    // ==========================================
    // TIMELINE STOP RESPONSE
    // ==========================================

    public record TimelineStop(

            int stopNo,

            UUID restaurantId,

            String restaurantName,

            double lat,

            double lng,

            String status,

            Double distanceFromPreviousKm,

            Instant readyAt,

            Instant collectedAt,

            Instant arrivedAt,

            Instant pickupDueAt,

            List<TimelineItem> items

    ) {
    }
}