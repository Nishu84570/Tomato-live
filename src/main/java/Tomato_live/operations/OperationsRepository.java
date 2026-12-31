package Tomato_live.operations;

import Tomato_live.operations.dto.DelayAnalyticsResponse;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Repository;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.UUID;


@Repository
public class OperationsRepository {

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(
                instant, java.time.ZoneOffset.UTC
        );
    }

    private final JdbcTemplate jdbc;


    public OperationsRepository(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }


    // =====================================================
    // ORDER OVERVIEW
    // =====================================================

    public OrderOverview getOrderOverview(Instant todayStart) {
        return getOrderOverview(todayStart, Instant.EPOCH);
    }

    public OrderOverview getOrderOverview(
            Instant todayStart,
            Instant periodStart
    ) {

        return jdbc.queryForObject(

                """
                SELECT

                    COUNT(*) AS total_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'PLACED'
                    ) AS placed_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'ACCEPTED'
                    ) AS accepted_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'READY'
                    ) AS ready_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'PICKED_UP'
                    ) AS picked_up_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'DELIVERED'
                    ) AS delivered_orders,

                    COUNT(*) FILTER (
                        WHERE status = 'CANCELLED'
                    ) AS cancelled_orders,

                    COUNT(*) FILTER (
                        WHERE status IN (
                            'PLACED',
                            'ACCEPTED',
                            'READY',
                            'PICKED_UP'
                        )
                    ) AS active_orders,

                    COUNT(*) FILTER (
                        WHERE payment_status = 'SUCCEEDED'
                    ) AS paid_orders,

                    COUNT(*) FILTER (
                        WHERE payment_status = 'REFUNDED'
                    ) AS refunded_orders,

                    COUNT(*) FILTER (
                        WHERE created_at >= ?
                    ) AS orders_today,

                    COALESCE(

                        SUM(total) FILTER (
                            WHERE status = 'DELIVERED'
                              AND payment_status = 'SUCCEEDED'
                        ),

                        0

                    ) AS delivered_value,

                    COALESCE(

                        SUM(total) FILTER (
                            WHERE payment_status = 'SUCCEEDED'
                        ),

                        0

                    ) AS paid_value,

                    COALESCE(

                        SUM(total) FILTER (
                            WHERE payment_status = 'REFUNDED'
                        ),

                        0

                    ) AS refunded_value

                FROM orders
                WHERE created_at >= ?
                """,

                (rs, rowNum) -> new OrderOverview(

                        rs.getLong("total_orders"),

                        rs.getLong("placed_orders"),

                        rs.getLong("accepted_orders"),

                        rs.getLong("ready_orders"),

                        rs.getLong("picked_up_orders"),

                        rs.getLong("delivered_orders"),

                        rs.getLong("cancelled_orders"),

                        rs.getLong("active_orders"),

                        rs.getLong("paid_orders"),

                        rs.getLong("refunded_orders"),

                        rs.getLong("orders_today"),

                        rs.getBigDecimal("delivered_value"),

                        rs.getBigDecimal("paid_value"),

                        rs.getBigDecimal("refunded_value")
                ),

                utc(todayStart),
                utc(periodStart)
        );
    }


    // =====================================================
    // REGISTERED ACTORS
    // =====================================================

    public ActorOverview getActorOverview() {
        return getActorOverview(Instant.EPOCH);
    }

    public ActorOverview getActorOverview(Instant periodStart) {

        return jdbc.queryForObject(

                """
                SELECT

                    COUNT(*) FILTER (
                        WHERE role = 'CUSTOMER'
                    ) AS customers,

                    COUNT(*) FILTER (
                        WHERE role = 'RESTAURANT'
                    ) AS restaurants,

                    COUNT(*) FILTER (
                        WHERE role = 'RIDER'
                    ) AS riders

                FROM users

                WHERE enabled = TRUE
                  AND created_at >= ?
                """,

                (rs, rowNum) -> new ActorOverview(

                        rs.getLong("customers"),

                        rs.getLong("restaurants"),

                        rs.getLong("riders")
                ),
                utc(periodStart)
        );
    }


    // =====================================================
    // DISPATCH METRICS
    // =====================================================

    public DispatchOverview getDispatchOverview() {
        return getDispatchOverview(Instant.EPOCH);
    }

    public DispatchOverview getDispatchOverview(Instant periodStart) {

        return jdbc.queryForObject(

                """
                SELECT

                    COUNT(*) FILTER (

                        WHERE status = 'READY'

                          AND rider_id IS NULL

                    ) AS waiting_orders,


                    COUNT(*) FILTER (

                        WHERE status = 'READY'

                          AND rider_id IS NOT NULL

                    ) AS assigned_ready_orders,


                    COUNT(*) FILTER (

                        WHERE status = 'PICKED_UP'

                    ) AS out_for_delivery,


                    COUNT(*) FILTER (

                        WHERE status = 'READY'

                          AND rider_id IS NULL

                          AND ready_at <=

                              NOW() - INTERVAL '60 seconds'

                    ) AS delayed_assignments,


                    COALESCE(

                        MAX(

                            EXTRACT(
                                EPOCH FROM (NOW() - ready_at)
                            )

                        ) FILTER (

                            WHERE status = 'READY'

                              AND rider_id IS NULL

                              AND ready_at IS NOT NULL
                        ),

                        0

                    ) AS oldest_waiting_seconds,


                    COALESCE(

                        AVG(

                            EXTRACT(
                                EPOCH FROM (NOW() - ready_at)
                            )

                        ) FILTER (

                            WHERE status = 'READY'

                              AND rider_id IS NULL

                              AND ready_at IS NOT NULL
                        ),

                        0

                    ) AS average_waiting_seconds,


                    COUNT(DISTINCT rider_id) FILTER (

                        WHERE status IN (
                            'READY',
                            'PICKED_UP'
                        )

                    ) AS riders_with_active_orders,


                    COUNT(*) FILTER (

                        WHERE rider_id IS NOT NULL

                          AND status IN (
                              'READY',
                              'PICKED_UP'
                          )

                    ) AS active_assignments

                FROM orders
                WHERE created_at >= ?
                """,

                (rs, rowNum) -> new DispatchOverview(

                        rs.getLong("waiting_orders"),

                        rs.getLong("assigned_ready_orders"),

                        rs.getLong("out_for_delivery"),

                        rs.getLong("delayed_assignments"),

                        rs.getLong("oldest_waiting_seconds"),

                        rs.getDouble("average_waiting_seconds"),

                        rs.getLong("riders_with_active_orders"),

                        rs.getLong("active_assignments")
                ),
                utc(periodStart)
        );
    }


    // =====================================================
    // DELAY CLASSIFICATION
    // =====================================================

    private static final String DELAY_CTE = """

            WITH classified_orders AS (

                SELECT

                    id,

                    status,

                    CASE

                        WHEN status = 'ACCEPTED'

                            AND preparation_due_at IS NOT NULL

                            AND preparation_due_at < NOW()

                        THEN 'PREPARATION_OVERDUE'


                        WHEN status = 'READY'

                            AND rider_id IS NULL

                            AND ready_at <=

                                NOW() - INTERVAL '60 seconds'

                        THEN 'RIDER_ASSIGNMENT_DELAY'


                        WHEN status = 'READY'

                            AND rider_id IS NOT NULL

                            AND ready_at <=

                                NOW() - INTERVAL '600 seconds'

                        THEN 'PICKUP_DELAY'


                        WHEN status = 'PICKED_UP'

                            AND picked_up_at <=

                                NOW() - INTERVAL '2700 seconds'

                        THEN 'DELIVERY_TAKING_LONGER'


                        ELSE 'NO_DELAY_DETECTED'

                    END AS delay_reason,


                    CASE

                        WHEN status = 'ACCEPTED'

                        THEN preparation_due_at


                        WHEN status = 'READY'

                            AND rider_id IS NULL

                        THEN ready_at + INTERVAL '60 seconds'


                        WHEN status = 'READY'

                            AND rider_id IS NOT NULL

                        THEN ready_at + INTERVAL '600 seconds'


                        WHEN status = 'PICKED_UP'

                        THEN picked_up_at + INTERVAL '2700 seconds'


                        ELSE NULL

                    END AS reference_time

                FROM orders

                WHERE status IN (

                    'ACCEPTED',

                    'READY',

                    'PICKED_UP'
                )

                  AND payment_status = 'SUCCEEDED'
                  AND created_at >= ?
            )

            """;


    // =====================================================
    // COUNT MONITORED AND DELAYED ORDERS
    // =====================================================

    public DelayTotals getDelayTotals() {
        return getDelayTotals(Instant.EPOCH);
    }

    public DelayTotals getDelayTotals(Instant periodStart) {

        return jdbc.queryForObject(

                DELAY_CTE + """

                SELECT

                    COUNT(*) AS monitored_orders,

                    COUNT(*) FILTER (

                        WHERE delay_reason <> 'NO_DELAY_DETECTED'

                    ) AS delayed_orders

                FROM classified_orders
                """,

                (rs, rowNum) -> new DelayTotals(

                        rs.getLong("monitored_orders"),

                        rs.getLong("delayed_orders")
                ),
                utc(periodStart)
        );
    }


    // =====================================================
    // GROUP DELAYS BY REASON
    // =====================================================

    public List<DelayAnalyticsResponse.ReasonSummary>
    getDelayReasons() {
        return getDelayReasons(Instant.EPOCH);
    }

    public List<DelayAnalyticsResponse.ReasonSummary>
    getDelayReasons(Instant periodStart) {

        return jdbc.query(

                DELAY_CTE + """

                SELECT

                    delay_reason,

                    COUNT(*) AS order_count

                FROM classified_orders

                WHERE delay_reason <> 'NO_DELAY_DETECTED'

                GROUP BY delay_reason

                ORDER BY order_count DESC, delay_reason
                """,

                (rs, rowNum) ->

                        new DelayAnalyticsResponse.ReasonSummary(

                                rs.getString("delay_reason"),

                                rs.getLong("order_count")
                        ),
                utc(periodStart)
        );
    }


    // =====================================================
    // FIND MOST OVERDUE ORDERS
    // =====================================================

    public List<DelayAnalyticsResponse.DelayedOrder>
    getDelayedOrders(int limit) {
        return getDelayedOrders(limit, Instant.EPOCH);
    }

    public List<DelayAnalyticsResponse.DelayedOrder>
    getDelayedOrders(int limit, Instant periodStart) {

        return jdbc.query(

                DELAY_CTE + """

                SELECT

                    id,

                    status,

                    delay_reason,

                    reference_time,

                    GREATEST(

                        0,

                        EXTRACT(

                            EPOCH FROM (

                                NOW() - reference_time
                            )
                        )

                    ) AS delay_seconds

                FROM classified_orders

                WHERE delay_reason <> 'NO_DELAY_DETECTED'

                ORDER BY delay_seconds DESC, id

                LIMIT ?
                """,

                (rs, rowNum) ->

                        new DelayAnalyticsResponse.DelayedOrder(

                                rs.getObject("id", UUID.class),

                                rs.getString("status"),

                                rs.getString("delay_reason"),

                                rs.getLong("delay_seconds"),

                                rs.getObject(

                                        "reference_time",

                                        OffsetDateTime.class

                                ).toInstant()
                        ),

                utc(periodStart),
                limit
        );
    }


    // =====================================================
    // INTERNAL RECORDS
    // =====================================================

    public record OrderOverview(

            long totalOrders,

            long placedOrders,

            long acceptedOrders,

            long readyOrders,

            long pickedUpOrders,

            long deliveredOrders,

            long cancelledOrders,

            long activeOrders,

            long paidOrders,

            long refundedOrders,

            long ordersToday,

            BigDecimal deliveredValue,

            BigDecimal paidValue,

            BigDecimal refundedValue

    ) {
    }


    public record ActorOverview(

            long customers,

            long restaurants,

            long riders

    ) {
    }


    public record DispatchOverview(

            long waitingOrders,

            long assignedReadyOrders,

            long outForDelivery,

            long delayedAssignments,

            long oldestWaitingSeconds,

            double averageWaitingSeconds,

            long ridersWithActiveOrders,

            long activeAssignments

    ) {
    }


    public record DelayTotals(

            long monitoredOrders,

            long delayedOrders

    ) {
    }
}