package Tomato_live.dispatch;

import Tomato_live.order.Order;

import Tomato_live.user.User;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

public final class DeliveryPoolPolicy {

    private DeliveryPoolPolicy() {
    }


    // ==========================================
    // SHARED DEMO DELIVERY ELIGIBILITY
    //
    // Required SQL aliases:
    // orders = o
    // restaurant user = restaurant
    // ==========================================

    public static final String DEMO_ORDER_SQL = """
        (
            o.auto_managed = TRUE

            AND restaurant.role = 'RESTAURANT'

            AND (

                (
                    NOT EXISTS (

                        SELECT 1

                        FROM order_pickup_stops s

                        WHERE s.order_id = o.id
                    )

                    AND restaurant.email LIKE
                        'demo-restaurant-%@tomato.invalid'
                )

                OR

                (
                    EXISTS (

                        SELECT 1

                        FROM order_pickup_stops s

                        WHERE s.order_id = o.id
                    )

                    AND NOT EXISTS (

                        SELECT 1

                        FROM order_pickup_stops s

                        WHERE s.order_id = o.id

                          AND s.auto_managed = FALSE
                    )

                    AND (

                        restaurant.email LIKE
                            'demo-restaurant-%@tomato.invalid'

                        OR EXISTS (

                            SELECT 1

                            FROM customer_checkout_details d

                            WHERE d.order_id = o.id

                              AND d.simulated = TRUE
                        )
                    )
                )
            )
        )
        """;


    // ==========================================
    // IDENTIFY ORDER DELIVERY POOL
    // ==========================================

    public static Pool classify(

            JdbcTemplate jdbc,

            Order order,

            User customer,

            User restaurant

    ) {

        if (reserved(

                customer.getEmail(),

                "eval-"

        )

                && reserved(

                        restaurant.getEmail(),

                        "eval-"
                )) {

            return new Pool(

                    PoolType.EVALUATION,

                    false
            );
        }

        Pool result = jdbc.queryForObject(

                """
                SELECT

                    EXISTS (

                        SELECT 1

                        FROM order_pickup_stops s

                        WHERE s.order_id = o.id

                    ) AS multi_stop,

                """

                + DEMO_ORDER_SQL

                + """
                    AS demo_delivery

                FROM orders o

                JOIN users restaurant

                    ON restaurant.id = o.restaurant_id

                WHERE o.id = ?
                """,

                (rs, rowNum) ->

                        new Pool(

                                rs.getBoolean("demo_delivery")

                                        ? PoolType.DEMO

                                        : PoolType.NORMAL,

                                rs.getBoolean("multi_stop")
                        ),

                order.getId()
        );

        if (result != null) {

            return result;
        }

        return new Pool(

                reserved(

                        restaurant.getEmail(),

                        "demo-restaurant-"

                )

                        ? PoolType.DEMO

                        : PoolType.NORMAL,

                false
        );
    }


    // ==========================================
    // VALIDATE RIDER POOL
    // ==========================================

    public static boolean matches(

            Pool pool,

            User rider

    ) {

        if (rider == null

                || !rider.isEnabled()

                || !"RIDER".equals(
                        rider.getRole().name()
                )) {

            return false;
        }

        return switch (pool.type()) {

            case EVALUATION ->

                    reserved(

                            rider.getEmail(),

                            "eval-"
                    );

            case DEMO ->

                    reserved(

                            rider.getEmail(),

                            "demo-rider-"
                    );

            case NORMAL ->

                    !reserved(

                            rider.getEmail(),

                            "eval-"

                    )

                    && !reserved(

                            rider.getEmail(),

                            "demo-rider-"
                    );
        };
    }


    // ==========================================
    // CHECK MULTI-STOP ORDER
    // ==========================================

    public static boolean hasPickupRoute(

            JdbcTemplate jdbc,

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


    // ==========================================
    // RESERVED ACCOUNT IDENTIFICATION
    // ==========================================

    public static boolean reserved(

            String email,

            String prefix

    ) {

        return email != null

                && email.startsWith(prefix)

                && email.endsWith("@tomato.invalid");
    }


    public enum PoolType {

        EVALUATION,

        DEMO,

        NORMAL
    }


    public record Pool(

            PoolType type,

            boolean multiStop

    ) {}
}