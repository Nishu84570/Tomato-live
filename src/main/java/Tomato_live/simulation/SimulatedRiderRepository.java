package Tomato_live.simulation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;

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