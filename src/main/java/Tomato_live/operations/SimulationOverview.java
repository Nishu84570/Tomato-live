package Tomato_live.operations;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

public record SimulationOverview(
        long incoming,
        long preparing,
        long ready,
        long recentlyCollected,
        long pendingOffers,
        long assigned,
        long delivering,
        long recentlyDelivered,
        long idleRiders,
        long simulatedRiders
) {

    private static final String SQL = """
        WITH permitted AS (
            SELECT id FROM users
            WHERE id = ?
              AND enabled = TRUE
              AND (
                  (role = 'RESTAURANT'
                   AND email LIKE 'demo-restaurant-%@tomato.invalid')
                  OR
                  (role = 'RIDER'
                   AND email LIKE 'demo-rider-%@tomato.invalid')
              )
        ),
        demo_restaurants AS (
            SELECT id FROM users
            WHERE enabled = TRUE
              AND role = 'RESTAURANT'
              AND email LIKE 'demo-restaurant-%@tomato.invalid'
        ),
        demo_riders AS (
            SELECT s.rider_id, s.active_order_id
            FROM simulated_riders s
            JOIN users u ON u.id = s.rider_id
            WHERE s.enabled = TRUE
              AND u.enabled = TRUE
              AND u.role = 'RIDER'
              AND u.email LIKE 'demo-rider-%@tomato.invalid'
        ),
        relevant_orders AS MATERIALIZED (
            SELECT *
            FROM orders
            WHERE payment_status = 'SUCCEEDED'
              AND (
                  status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP')
                  OR (
                      status = 'DELIVERED'
                      AND delivered_at >= CURRENT_TIMESTAMP - INTERVAL '15 minutes'
                  )
              )
        ),
        kitchen_events AS (
            SELECT
                CASE
                    WHEN p.collected_at IS NOT NULL THEN 'COLLECTED'
                    WHEN p.ready_at IS NOT NULL THEN 'READY'
                    WHEN p.accepted_at IS NOT NULL THEN 'PREPARING'
                    ELSE 'INCOMING'
                END AS phase,
                p.collected_at
            FROM order_pickup_stops p
            JOIN relevant_orders o ON o.id = p.order_id
            JOIN demo_restaurants r ON r.id = p.restaurant_id

            UNION ALL

            SELECT
                CASE
                    WHEN o.status IN ('PICKED_UP', 'DELIVERED') THEN 'COLLECTED'
                    WHEN o.status = 'READY' THEN 'READY'
                    WHEN o.status = 'ACCEPTED' THEN 'PREPARING'
                    ELSE 'INCOMING'
                END,
                o.picked_up_at
            FROM relevant_orders o
            JOIN demo_restaurants r ON r.id = o.restaurant_id
            WHERE NOT EXISTS (
                SELECT 1 FROM order_pickup_stops p
                WHERE p.order_id = o.id
            )
        ),
        kitchen AS (
            SELECT
                COUNT(*) FILTER (WHERE phase = 'INCOMING') AS incoming,
                COUNT(*) FILTER (WHERE phase = 'PREPARING') AS preparing,
                COUNT(*) FILTER (WHERE phase = 'READY') AS ready,
                COUNT(*) FILTER (
                    WHERE phase = 'COLLECTED'
                    AND collected_at >= CURRENT_TIMESTAMP - INTERVAL '15 minutes'
                ) AS recently_collected
            FROM kitchen_events
        ),
        delivery AS (
            SELECT
                COUNT(*) FILTER (
                    WHERE o.status IN ('PLACED', 'ACCEPTED', 'READY')
                ) AS assigned,
                COUNT(*) FILTER (
                    WHERE o.status = 'PICKED_UP'
                ) AS delivering,
                COUNT(*) FILTER (
                    WHERE o.status = 'DELIVERED'
                ) AS recently_delivered
            FROM relevant_orders o
            JOIN demo_riders r ON r.rider_id = o.rider_id
        ),
        offers AS (
            SELECT COUNT(*) AS pending_offers
            FROM rider_offers f
            JOIN demo_riders r ON r.rider_id = f.rider_id
            WHERE f.status = 'PENDING'
              AND f.expires_at > CURRENT_TIMESTAMP
        ),
        fleet AS (
            SELECT
                COUNT(*) AS simulated_riders,
                COUNT(*) FILTER (
                    WHERE r.active_order_id IS NULL
                    AND NOT EXISTS (
                        SELECT 1 FROM relevant_orders o
                        WHERE o.rider_id = r.rider_id
                          AND o.status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP')
                    )
                ) AS idle_riders
            FROM demo_riders r
        )
        SELECT k.*, d.*, f.*, a.*
        FROM permitted
        CROSS JOIN kitchen k
        CROSS JOIN delivery d
        CROSS JOIN offers f
        CROSS JOIN fleet a
        """;

    static SimulationOverview read(
            JdbcTemplate jdbc,
            UUID actorId,
            boolean simulationEnabled
    ) {

        if (!simulationEnabled) {
            return null;
        }

        return jdbc.query(
                SQL,
                (rs, row) -> new SimulationOverview(
                        rs.getLong("incoming"),
                        rs.getLong("preparing"),
                        rs.getLong("ready"),
                        rs.getLong("recently_collected"),
                        rs.getLong("pending_offers"),
                        rs.getLong("assigned"),
                        rs.getLong("delivering"),
                        rs.getLong("recently_delivered"),
                        rs.getLong("idle_riders"),
                        rs.getLong("simulated_riders")
                ),
                actorId
        ).stream().findFirst().orElse(null);
    }
}
