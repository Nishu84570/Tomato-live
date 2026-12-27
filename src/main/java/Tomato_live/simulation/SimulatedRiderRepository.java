package Tomato_live.simulation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;


@Repository
public class SimulatedRiderRepository {

    private final JdbcTemplate jdbc;


    public SimulatedRiderRepository(
            JdbcTemplate jdbc
    ) {

        this.jdbc = jdbc;
    }


    // =====================================================
    // REGISTER DEMO RIDER
    // =====================================================

    public boolean register(

            UUID riderId,

            double lat,

            double lng,

            double speedKmh

    ) {

        int inserted = jdbc.update(

                """
                INSERT INTO simulated_riders (

                    rider_id,

                    current_lat,

                    current_lng,

                    speed_kmh,

                    enabled
                )

                SELECT id, ?, ?, ?, FALSE

                FROM users

                WHERE id = ?

                  AND role = 'RIDER'

                  AND enabled = TRUE

                  AND email LIKE 'demo-rider-%@tomato.invalid'

                ON CONFLICT (rider_id)

                DO NOTHING
                """,

                lat,

                lng,

                speedKmh,

                riderId
        );

        return inserted == 1;
    }


    // =====================================================
    // ENABLE OR DISABLE SIMULATED RIDER
    // =====================================================

    public boolean setEnabled(

            UUID riderId,

            boolean enabled

    ) {

        return jdbc.update(

                """
                UPDATE simulated_riders s

                SET enabled = ?,

                    updated_at = clock_timestamp()

                WHERE s.rider_id = ?

                  AND EXISTS (

                      SELECT 1

                      FROM users u

                      WHERE u.id = s.rider_id

                        AND u.role = 'RIDER'

                        AND u.enabled = TRUE

                        AND u.email LIKE
                            'demo-rider-%@tomato.invalid'
                  )
                """,

                enabled,

                riderId

        ) == 1;
    }


    // =====================================================
    // LOAD ENABLED SIMULATED RIDERS
    // =====================================================

    public List<UUID> findEnabledRiderIds(
            int limit
    ) {

        return jdbc.query(

                """
                SELECT s.rider_id

                FROM simulated_riders s

                JOIN users u

                    ON u.id = s.rider_id

                WHERE s.enabled = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RIDER'

                  AND u.email LIKE
                      'demo-rider-%@tomato.invalid'

                ORDER BY

                    s.last_tick_at ASC NULLS FIRST,

                    s.rider_id

                LIMIT ?
                """,

                (rs, rowNum) ->

                        rs.getObject(
                                "rider_id",
                                UUID.class
                        ),

                limit
        );
    }


    /**
     * Batch heartbeat refresh for genuinely idle simulated riders.
     * Active orders, pending offers and pickup waits use the original path.
     */
    public List<IdleRiderHeartbeat> refreshIdleRiders(
            List<UUID> riderIds,
            Instant cutoff
    ) {
        if (riderIds.isEmpty()) {
            return List.of();
        }

        String placeholders = String.join(
                ", ",
                Collections.nCopies(riderIds.size(), "?")
        );

        List<Object> args = new ArrayList<>(riderIds);

        args.add(OffsetDateTime.ofInstant(
                cutoff,
                java.time.ZoneOffset.UTC
        ));

        return jdbc.query("""
                WITH idle AS (
                    SELECT s.rider_id
                    FROM simulated_riders s
                    JOIN users u ON u.id = s.rider_id
                    JOIN rider_profiles rp ON rp.user_id = s.rider_id
                    WHERE s.rider_id IN (%s)
                      AND s.enabled = TRUE
                      AND u.enabled = TRUE
                      AND u.role = 'RIDER'
                      AND u.email LIKE 'demo-rider-%%@tomato.invalid'
                      AND s.simulation_state = 'IDLE'
                      AND s.active_order_id IS NULL
                      AND (
                          s.last_tick_at IS NULL
                          OR s.last_tick_at <= ?
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM orders o
                          WHERE o.rider_id = s.rider_id
                            AND o.status IN ('READY', 'PICKED_UP')
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM rider_offers ro
                          WHERE ro.rider_id = s.rider_id
                            AND ro.status = 'PENDING'
                            AND ro.expires_at > clock_timestamp()
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM simulation_pickup_waits w
                          WHERE w.rider_id = s.rider_id
                      )
                    ORDER BY s.rider_id
                    FOR UPDATE OF s SKIP LOCKED
                )
                UPDATE simulated_riders s
                SET last_tick_at = clock_timestamp(),
                    updated_at = clock_timestamp()
                FROM idle
                WHERE s.rider_id = idle.rider_id
                RETURNING s.rider_id, s.current_lat, s.current_lng
                """.formatted(placeholders),

                (rs, rowNum) -> new IdleRiderHeartbeat(
                        rs.getObject("rider_id", UUID.class),
                        rs.getDouble("current_lat"),
                        rs.getDouble("current_lng")
                ),

                args.toArray()
        );
    }

    public record IdleRiderHeartbeat(
            UUID riderId,
            double lat,
            double lng
    ) {}


    /**
     * Select eligible candidates and refresh genuinely idle riders
     * in a single database operation.
     */
    public IdleTickBatch refreshIdleBatch(
            int limit,
            Instant cutoff
    ) {
        List<IdleTickCandidate> candidates = jdbc.query("""
                WITH candidates AS MATERIALIZED (
                    SELECT s.rider_id, s.last_tick_at
                    FROM simulated_riders s
                    JOIN users u ON u.id = s.rider_id
                    WHERE s.enabled = TRUE
                      AND u.enabled = TRUE
                      AND u.role = 'RIDER'
                      AND u.email LIKE 'demo-rider-%@tomato.invalid'
                    ORDER BY s.last_tick_at ASC NULLS FIRST,
                             s.rider_id
                    LIMIT ?
                ),
                idle AS (
                    SELECT s.rider_id
                    FROM simulated_riders s
                    JOIN candidates c ON c.rider_id = s.rider_id
                    JOIN users u ON u.id = s.rider_id
                    JOIN rider_profiles rp ON rp.user_id = s.rider_id
                    WHERE s.enabled = TRUE
                      AND u.enabled = TRUE
                      AND u.role = 'RIDER'
                      AND u.email LIKE 'demo-rider-%@tomato.invalid'
                      AND s.simulation_state = 'IDLE'
                      AND s.active_order_id IS NULL
                      AND (
                          s.last_tick_at IS NULL
                          OR s.last_tick_at <= ?
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM orders o
                          WHERE o.rider_id = s.rider_id
                            AND o.status IN ('READY', 'PICKED_UP')
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM rider_offers ro
                          WHERE ro.rider_id = s.rider_id
                            AND ro.status = 'PENDING'
                            AND ro.expires_at > clock_timestamp()
                      )
                      AND NOT EXISTS (
                          SELECT 1 FROM simulation_pickup_waits w
                          WHERE w.rider_id = s.rider_id
                      )
                    ORDER BY s.rider_id
                    FOR UPDATE OF s SKIP LOCKED
                ),
                refreshed AS (
                    UPDATE simulated_riders s
                    SET last_tick_at = clock_timestamp(),
                        updated_at = clock_timestamp()
                    FROM idle
                    WHERE s.rider_id = idle.rider_id
                    RETURNING s.rider_id,
                              s.current_lat,
                              s.current_lng
                )
                SELECT c.rider_id,
                       r.rider_id AS refreshed_id,
                       r.current_lat,
                       r.current_lng
                FROM candidates c
                LEFT JOIN refreshed r
                    ON r.rider_id = c.rider_id
                ORDER BY c.last_tick_at ASC NULLS FIRST,
                         c.rider_id
                """,
                (rs, rowNum) -> {

                    UUID riderId =
                            rs.getObject("rider_id", UUID.class);

                    UUID refreshedId =
                            rs.getObject("refreshed_id", UUID.class);

                    IdleRiderHeartbeat heartbeat =
                            refreshedId == null
                            ? null
                            : new IdleRiderHeartbeat(
                                    riderId,
                                    rs.getDouble("current_lat"),
                                    rs.getDouble("current_lng")
                            );

                    return new IdleTickCandidate(
                            riderId,
                            heartbeat
                    );
                },
                Math.max(1, Math.min(limit, 500)),
                OffsetDateTime.ofInstant(
                        cutoff,
                        java.time.ZoneOffset.UTC
                )
        );

        List<UUID> riderIds = new ArrayList<>();
        List<IdleRiderHeartbeat> heartbeats = new ArrayList<>();

        for (IdleTickCandidate candidate : candidates) {
            riderIds.add(candidate.riderId());

            if (candidate.heartbeat() != null) {
                heartbeats.add(candidate.heartbeat());
            }
        }

        return new IdleTickBatch(riderIds, heartbeats);
    }

    private record IdleTickCandidate(
            UUID riderId,
            IdleRiderHeartbeat heartbeat
    ) {}

    public static final class IdleTickBatch {

        private final List<UUID> riderIds;
        private final List<IdleRiderHeartbeat> heartbeats;

        private IdleTickBatch(
                List<UUID> riderIds,
                List<IdleRiderHeartbeat> heartbeats
        ) {
            this.riderIds = List.copyOf(riderIds);
            this.heartbeats = List.copyOf(heartbeats);
        }

        public List<UUID> riderIds() {
            return riderIds;
        }

        public List<IdleRiderHeartbeat> heartbeats() {
            return heartbeats;
        }
    }


    // =====================================================
    // LOCK SIMULATED RIDER
    // =====================================================

    public Optional<SimulatedRider> findForUpdate(
            UUID riderId
    ) {

        return jdbc.query(

                """
                SELECT s.*

                FROM simulated_riders s

                JOIN users u

                    ON u.id = s.rider_id

                WHERE s.rider_id = ?

                  AND s.enabled = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RIDER'

                  AND u.email LIKE
                      'demo-rider-%@tomato.invalid'

                FOR UPDATE OF s SKIP LOCKED
                """,

                RIDER_MAPPER,

                riderId

        ).stream().findFirst();
    }


    // =====================================================
    // UPDATE SIMULATION STATE AND POSITION
    // =====================================================

    public void update(

            UUID riderId,

            double lat,

            double lng,

            SimulationState state,

            UUID orderId

    ) {

        int updated = jdbc.update(

                """
                UPDATE simulated_riders

                SET current_lat = ?,

                    current_lng = ?,

                    simulation_state = ?,

                    active_order_id = ?,

                    last_tick_at = clock_timestamp(),

                    updated_at = clock_timestamp()

                WHERE rider_id = ?

                  AND enabled = TRUE
                """,

                lat,

                lng,

                state.name(),

                orderId,

                riderId
        );


        if (updated != 1) {

            throw new IllegalStateException(

                    "Unable to update simulated rider"
            );
        }
    }


    // =====================================================
    // ROW MAPPER
    // =====================================================

    private static final RowMapper<SimulatedRider>
            RIDER_MAPPER = (rs, rowNum) -> {

        OffsetDateTime lastTick = rs.getObject(

                "last_tick_at",

                OffsetDateTime.class
        );


        return new SimulatedRider(

                rs.getObject("rider_id", UUID.class),

                rs.getBoolean("enabled"),

                rs.getDouble("current_lat"),

                rs.getDouble("current_lng"),

                rs.getDouble("speed_kmh"),

                SimulationState.valueOf(

                        rs.getString("simulation_state")
                ),

                rs.getObject(
                        "active_order_id",
                        UUID.class
                ),

                lastTick == null

                        ? null

                        : lastTick.toInstant()
        );
    };


    // =====================================================
    // SIMULATION STATES
    // =====================================================

    public enum SimulationState {

        IDLE,

        MOVING_TO_PICKUP,

        MOVING_TO_CUSTOMER
    }


    // =====================================================
    // SIMULATED RIDER RECORD
    // =====================================================

    public record SimulatedRider(

            UUID riderId,

            boolean enabled,

            double lat,

            double lng,

            double speedKmh,

            SimulationState state,

            UUID activeOrderId,

            Instant lastTickAt

    ) {
    }
}