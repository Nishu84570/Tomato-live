package Tomato_live.simulation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
public class SimulationPickupWaitService {

    public static final long PICKUP_WAIT_SECONDS = 25L;

    private final JdbcTemplate jdbc;

    public SimulationPickupWaitService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ==========================================
    // START RESTAURANT PICKUP WAIT
    // ==========================================

    public PickupWait begin(
            UUID riderId,
            UUID orderId,
            Integer stopNo
    ) {

        int normalizedStop =
                normalizeStop(stopNo);

        jdbc.update(
                """
                INSERT INTO simulation_pickup_waits (
                    rider_id,
                    order_id,
                    stop_no,
                    arrived_at
                )
                VALUES (?, ?, ?, clock_timestamp())

                ON CONFLICT (rider_id)
                DO UPDATE SET

                    order_id = EXCLUDED.order_id,
                    stop_no = EXCLUDED.stop_no,

                    arrived_at = CASE

                        WHEN simulation_pickup_waits.order_id
                                = EXCLUDED.order_id

                         AND simulation_pickup_waits.stop_no
                                = EXCLUDED.stop_no

                        THEN simulation_pickup_waits.arrived_at

                        ELSE EXCLUDED.arrived_at

                    END
                """,
                riderId,
                orderId,
                normalizedStop
        );

        return find(
                riderId,
                orderId,
                stopNo
        ).orElseThrow(() ->
                new IllegalStateException(
                        "Unable to start pickup waiting"
                )
        );
    }

    // ==========================================
    // FIND ACTIVE PICKUP WAIT
    // ==========================================

    public Optional<PickupWait> find(
            UUID riderId,
            UUID orderId,
            Integer stopNo
    ) {

        return jdbc.query(
                """
                SELECT
                    rider_id,
                    order_id,
                    stop_no,
                    arrived_at

                FROM simulation_pickup_waits

                WHERE rider_id = ?
                  AND order_id = ?
                  AND stop_no = ?
                """,

                (rs, rowNum) -> new PickupWait(

                        rs.getObject(
                                "rider_id",
                                UUID.class
                        ),

                        rs.getObject(
                                "order_id",
                                UUID.class
                        ),

                        rs.getInt("stop_no"),

                        rs.getObject(
                                "arrived_at",
                                OffsetDateTime.class
                        ).toInstant()
                ),

                riderId,
                orderId,
                normalizeStop(stopNo)

        ).stream().findFirst();
    }

    // ==========================================
    // REMOVE COMPLETED PICKUP WAIT
    // ==========================================

    public void clear(
            UUID riderId,
            UUID orderId,
            Integer stopNo
    ) {

        jdbc.update(
                """
                DELETE FROM simulation_pickup_waits
                WHERE rider_id = ?
                  AND order_id = ?
                  AND stop_no = ?
                """,

                riderId,
                orderId,
                normalizeStop(stopNo)
        );
    }

    // ==========================================
    // REMOVE PREVIOUS RIDER WAIT
    // ==========================================

    public void clearRider(UUID riderId) {

        jdbc.update(
                """
                DELETE FROM simulation_pickup_waits
                WHERE rider_id = ?
                """,
                riderId
        );
    }

    private int normalizeStop(Integer stopNo) {

        // Stop zero represents a legacy single-pickup order.

        return stopNo == null
                ? 0
                : Math.max(0, stopNo);
    }

    // ==========================================
    // PICKUP WAIT CONTRACT
    // ==========================================

    public record PickupWait(
            UUID riderId,
            UUID orderId,
            int stopNo,
            Instant arrivedAt
    ) {

        public Instant pickupDueAt() {

            return arrivedAt.plusSeconds(
                    PICKUP_WAIT_SECONDS
            );
        }

        public boolean completed(Instant now) {

            return !now.isBefore(
                    pickupDueAt()
            );
        }
    }
}