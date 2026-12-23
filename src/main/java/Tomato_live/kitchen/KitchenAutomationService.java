package Tomato_live.kitchen;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class KitchenAutomationService {

    private final JdbcTemplate jdbc;
    private final NotificationService notificationService;

    public KitchenAutomationService(
            JdbcTemplate jdbc,
            NotificationService notificationService
    ) {
        this.jdbc = jdbc;
        this.notificationService = notificationService;
    }

    // Automatically accept paid orders

    @Transactional
    public int acceptPaidOrders(int batchSize) {

        int limit = validateBatchSize(batchSize);

        List<KitchenOrder> orders = jdbc.query(
                """
                SELECT
                    o.id,
                    o.customer_id,
                    o.restaurant_id,
                    o.planned_preparation_seconds,
                    r.default_prep_seconds

                FROM orders o

                JOIN restaurant_profiles r
                    ON r.user_id = o.restaurant_id

                JOIN users u
                    ON u.id = o.restaurant_id

                WHERE o.status = 'PLACED'
                  AND o.payment_status = 'SUCCEEDED'
                  AND o.auto_managed = TRUE
                  AND r.auto_managed = TRUE
                  AND u.enabled = TRUE

                ORDER BY o.created_at

                LIMIT ?

                FOR UPDATE OF o SKIP LOCKED
                """,

                (rs, rowNum) -> new KitchenOrder(

                        rs.getObject(
                                "id",
                                UUID.class
                        ),

                        rs.getObject(
                                "customer_id",
                                UUID.class
                        ),

                        rs.getObject(
                                "restaurant_id",
                                UUID.class
                        ),

                        rs.getObject(
                                "planned_preparation_seconds",
                                Integer.class
                        ),

                        rs.getInt("default_prep_seconds")
                ),

                limit
        );

        int acceptedCount = 0;

        for (KitchenOrder order : orders) {

            int preparationSeconds =
                    calculatePreparationTime(order);

            int updated = jdbc.update(
                    """
                    UPDATE orders

                    SET status = 'ACCEPTED',

                        accepted_at = clock_timestamp(),

                        preparation_due_at =
                            clock_timestamp()
                            + (? * INTERVAL '1 second'),

                        updated_at = clock_timestamp(),

                        version = version + 1

                    WHERE id = ?

                      AND status = 'PLACED'

                      AND payment_status = 'SUCCEEDED'

                      AND auto_managed = TRUE
                    """,

                    preparationSeconds,
                    order.orderId()
            );

            if (updated == 1) {

                notificationService.createNotification(
                        order.customerId(),
                        NotificationType.RESTAURANT_ACCEPTED,
                        "Restaurant accepted your order",
                        "Your food is being prepared.",
                        order.orderId(),
                        "RESTAURANT_ACCEPTED:" + order.orderId()
                );

                acceptedCount++;
            }
        }

        return acceptedCount;
    }

    // Calculate preparation time

    private int calculatePreparationTime(KitchenOrder order) {

        // Smart catalogue quote already accounts for item
        // preparation time and restaurant workload.

        if (order.plannedPreparationSeconds() != null
                && order.plannedPreparationSeconds() > 0) {

            return Math.max(
                    5,
                    order.plannedPreparationSeconds()
            );
        }

        // Fallback for orders without a catalogue preparation plan.

        Long activeOrders = jdbc.queryForObject(
                """
                SELECT COUNT(*)

                FROM orders

                WHERE restaurant_id = ?

                  AND status = 'ACCEPTED'
                """,

                Long.class,

                order.restaurantId()
        );

        long workload =
                activeOrders == null ? 0 : activeOrders;

        int additionalDelay =
                (int) Math.min(workload * 30, 900);

        return Math.max(
                5,
                order.defaultPreparationSeconds()
        ) + additionalDelay;
    }

    // Automatically mark prepared orders as READY

    @Transactional
    public int completePreparedOrders(int batchSize) {

        int limit = validateBatchSize(batchSize);

        List<PreparedOrder> orders = jdbc.query(
                """
                SELECT
                    o.id,
                    o.customer_id

                FROM orders o

                WHERE o.status = 'ACCEPTED'

                  AND o.payment_status = 'SUCCEEDED'

                  AND o.auto_managed = TRUE

                  AND o.preparation_due_at IS NOT NULL

                  AND o.preparation_due_at <= clock_timestamp()

                ORDER BY o.preparation_due_at

                LIMIT ?

                FOR UPDATE OF o SKIP LOCKED
                """,

                (rs, rowNum) -> new PreparedOrder(

                        rs.getObject(
                                "id",
                                UUID.class
                        ),

                        rs.getObject(
                                "customer_id",
                                UUID.class
                        )
                ),

                limit
        );

        int readyCount = 0;

        for (PreparedOrder order : orders) {

            int updated = jdbc.update(
                    """
                    UPDATE orders

                    SET status = 'READY',

                        ready_at = clock_timestamp(),

                        updated_at = clock_timestamp(),

                        version = version + 1

                    WHERE id = ?

                      AND status = 'ACCEPTED'

                      AND payment_status = 'SUCCEEDED'

                      AND auto_managed = TRUE

                      AND preparation_due_at <= clock_timestamp()
                    """,

                    order.orderId()
            );

            if (updated != 1) {
                continue;
            }

            // Persist dispatch job in the same transaction.

            enqueueDispatch(order.orderId());

            notificationService.createNotification(
                    order.customerId(),
                    NotificationType.FOOD_READY,
                    "Your food is ready",
                    "We are finding a nearby delivery partner.",
                    order.orderId(),
                    "FOOD_READY:" + order.orderId()
            );

            readyCount++;
        }

        return readyCount;
    }

    // Insert persistent dispatch job

    private void enqueueDispatch(UUID orderId) {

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
    }

    private int validateBatchSize(int batchSize) {

        return Math.max(
                1,
                Math.min(batchSize, 500)
        );
    }

    private record KitchenOrder(
            UUID orderId,
            UUID customerId,
            UUID restaurantId,
            Integer plannedPreparationSeconds,
            int defaultPreparationSeconds
    ) {}

    private record PreparedOrder(
            UUID orderId,
            UUID customerId
    ) {}
}