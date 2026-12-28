package Tomato_live.kitchen;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class KitchenWorkPrefilter {

    private static final String SQL = """
            SELECT
            EXISTS (
                    SELECT 1
                    FROM orders o
                    WHERE o.payment_status = 'SUCCEEDED'
                      AND o.auto_managed = TRUE
                      AND (
                          o.status = 'PLACED'
                          OR (
                              o.status = 'ACCEPTED'
                              AND o.preparation_due_at
                                  <= clock_timestamp()
                          )
                      )
                      AND NOT EXISTS (
                          SELECT 1
                          FROM order_pickup_stops s
                          WHERE s.order_id = o.id
                      )
                ) AS single_due,
            EXISTS (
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
                ) AS multi_due
            """;

    private final JdbcTemplate jdbc;

    private final AtomicReference<CompletableFuture<Snapshot>>
            inFlight = new AtomicReference<>();

    public KitchenWorkPrefilter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasSingleRestaurantWork() {
        return loadSnapshot().singleDue();
    }

    public boolean hasMultiRestaurantWork() {
        return loadSnapshot().multiDue();
    }

    private Snapshot loadSnapshot() {

        while (true) {

            CompletableFuture<Snapshot> existing =
                    inFlight.get();

            if (existing != null) {
                return existing.join();
            }

            CompletableFuture<Snapshot> current =
                    new CompletableFuture<>();

            if (!inFlight.compareAndSet(null, current)) {
                continue;
            }

            try {

                Snapshot snapshot = Objects.requireNonNull(
                        jdbc.queryForObject(
                                SQL,
                                (rs, rowNum) -> new Snapshot(
                                        rs.getBoolean("single_due"),
                                        rs.getBoolean("multi_due")
                                )
                        )
                );

                inFlight.compareAndSet(current, null);
                current.complete(snapshot);

                return snapshot;

            } catch (RuntimeException | Error exception) {

                inFlight.compareAndSet(current, null);
                current.completeExceptionally(exception);

                throw exception;

            } finally {

                inFlight.compareAndSet(current, null);
            }
        }
    }

    private record Snapshot(
            boolean singleDue,
            boolean multiDue
    ) {
    }
}