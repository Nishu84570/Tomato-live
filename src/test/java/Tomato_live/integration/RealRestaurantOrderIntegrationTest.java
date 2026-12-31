package Tomato_live.integration;

import Tomato_live.realworld.RealRestaurantOrderService;
import Tomato_live.realworld.RealWorldAccessService;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RealRestaurantOrderIntegrationTest
        extends IntegrationTestConfiguration {

    private UUID verifiedCustomer() {

        UUID id = createCustomer();

        jdbc.update("""
                UPDATE users
                SET email_verified_at = clock_timestamp(),
                    real_world_enrolled_at = clock_timestamp()
                WHERE id = ?
                """, id);

        return id;
    }

    private Jwt token(UUID user, String world) {

        Long version = jdbc.queryForObject(
            "SELECT auth_version FROM users WHERE id = ?",
            Long.class,
            user
        );

        return Jwt.withTokenValue("restaurant-workflow-test")
            .header("alg", "HS256")
            .subject(user.toString())
            .claim("role", "CUSTOMER")
            .claim("world", world)
            .claim("av", version)
            .build();
    }

    private UUID restaurant(UUID owner) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_restaurants (
                    id, name, description, city,
                    environment, active
                )
                VALUES (
                    ?, 'Test Kitchen', 'Sandbox',
                    'Test City', 'TEST', TRUE
                )
                """, id);

        jdbc.update("""
                INSERT INTO real_restaurant_members (
                    restaurant_id, user_id, member_role
                )
                VALUES (?, ?, 'OWNER')
                """, id, owner);

        return id;
    }

    private UUID order(
            UUID customer,
            UUID restaurant,
            boolean paid
    ) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_orders (
                    id, customer_id, restaurant_id,
                    environment, status, total_paise,
                    idempotency_key, request_hash,
                    fulfillment_status, delivery_address,
                    delivery_city, delivery_pincode
                )
                VALUES (
                    ?, ?, ?, 'TEST', 'PAYMENT_PENDING', 14900,
                    ?, ?, 'AWAITING_PAYMENT',
                    'Demo address', 'Test City', '250001'
                )
                """,
                id,
                customer,
                restaurant,
                UUID.randomUUID().toString(),
                "a".repeat(64)
        );

        if (paid) {

            UUID payment = UUID.randomUUID();

            String suffix = UUID.randomUUID()
                .toString().replace("-", "").substring(0, 14);

            // Local database fixtures; no Razorpay API call.

            jdbc.update("""
                    INSERT INTO razorpay_test_payments (
                        id, order_id, customer_id, amount_paise
                    )
                    VALUES (?, ?, ?, 14900)
                    """, payment, id, customer);

            jdbc.update("""
                    UPDATE razorpay_test_payments
                    SET provider_order_id = ?,
                        status = 'CREATED',
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """, "order_" + suffix, payment);

            jdbc.update("""
                    UPDATE razorpay_test_payments
                    SET provider_payment_id = ?,
                        status = 'VERIFIED',
                        verified_at = clock_timestamp(),
                        updated_at = clock_timestamp()
                    WHERE id = ?
                    """, "pay_" + suffix, payment);

            jdbc.update("""
                    UPDATE real_orders
                    SET status = 'TEST_PAYMENT_VERIFIED',
                        fulfillment_status = 'PLACED',
                        payment_verified_at = clock_timestamp(),
                        placed_at = clock_timestamp()
                    WHERE id = ?
                    """, id);
        }

        return id;
    }

    private RealRestaurantOrderService service() {
        return new RealRestaurantOrderService(
            jdbc, new RealWorldAccessService(jdbc)
        );
    }

    private RealRestaurantOrderService.ActionRequest action(
            String action
    ) {
        return new RealRestaurantOrderService.ActionRequest(
            action, null
        );
    }

    @Test
    void onlyPaidOrdersCanAdvanceAndRetryIsIdempotent() {

        transaction.executeWithoutResult(status -> {

            UUID owner = verifiedCustomer();
            UUID buyer = verifiedCustomer();

            UUID restaurant = restaurant(owner);

            UUID paid = order(buyer, restaurant, true);
            UUID unpaid = order(buyer, restaurant, false);

            Jwt jwt = token(owner, "REAL");

            var service = service();

            var orders = service.orders(
                jwt, restaurant, 20, 0
            );

            assertEquals(1, orders.size());
            assertEquals(paid, orders.getFirst().id());

            assertThrows(
                ResponseStatusException.class,
                () -> service.action(
                    jwt, restaurant, unpaid, action("ACCEPT")
                )
            );

            assertThrows(
                ResponseStatusException.class,
                () -> service.action(
                    jwt, restaurant, paid, action("READY")
                )
            );

            assertEquals(
                "ACCEPTED",
                service.action(
                    jwt, restaurant, paid, action("ACCEPT")
                ).fulfillmentStatus()
            );

            service.action(
                jwt, restaurant, paid, action("ACCEPT")
            );

            assertEquals(
                "PREPARING",
                service.action(
                    jwt, restaurant, paid,
                    action("START_PREPARATION")
                ).fulfillmentStatus()
            );

            assertEquals(
                "READY_FOR_PICKUP",
                service.action(
                    jwt, restaurant, paid, action("READY")
                ).fulfillmentStatus()
            );

            Long events = jdbc.queryForObject("""
                    SELECT count(*)
                    FROM real_order_fulfillment_events
                    WHERE order_id = ?
                    """,
                    Long.class,
                    paid
            );

            assertEquals(3L, events.longValue());

            status.setRollbackOnly();
        });
    }

    @Test
    void otherRestaurantsCannotAccessOrder() {

        transaction.executeWithoutResult(status -> {

            UUID owner = verifiedCustomer();
            UUID outsider = verifiedCustomer();

            UUID restaurant = restaurant(owner);

            UUID otherRestaurant = restaurant(outsider);

            UUID paid = order(
                verifiedCustomer(), restaurant, true
            );

            var service = service();

            assertThrows(
                ResponseStatusException.class,
                () -> service.orders(
                    token(outsider, "REAL"), restaurant, 20, 0
                )
            );

            assertThrows(
                ResponseStatusException.class,
                () -> service.action(
                    token(outsider, "REAL"),
                    otherRestaurant,
                    paid,
                    action("ACCEPT")
                )
            );

            assertThrows(
                ResponseStatusException.class,
                () -> service.orders(
                    token(owner, "VIRTUAL"), restaurant, 20, 0
                )
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void rejectionIsNotACompletedRefund() {

        transaction.executeWithoutResult(status -> {

            UUID owner = verifiedCustomer();

            UUID restaurant = restaurant(owner);

            UUID paid = order(
                verifiedCustomer(), restaurant, true
            );

            var service = service();

            Jwt jwt = token(owner, "REAL");

            assertThrows(
                ResponseStatusException.class,
                () -> service.action(
                    jwt, restaurant, paid, action("REJECT")
                )
            );

            var result = service.action(
                jwt,
                restaurant,
                paid,
                new RealRestaurantOrderService.ActionRequest(
                    "REJECT", "Item unavailable"
                )
            );

            assertEquals(
                "REJECTION_REQUESTED",
                result.fulfillmentStatus()
            );

            assertEquals(
                "VERIFIED",
                jdbc.queryForObject("""
                    SELECT status
                    FROM razorpay_test_payments
                    WHERE order_id = ?
                    """,
                    String.class,
                    paid
                )
            );

            assertThrows(
                ResponseStatusException.class,
                () -> service.action(
                    jwt, restaurant, paid, action("ACCEPT")
                )
            );

            status.setRollbackOnly();
        });
    }
}
