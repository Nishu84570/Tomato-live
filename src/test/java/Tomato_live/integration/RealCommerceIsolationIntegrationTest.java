package Tomato_live.integration;

import Tomato_live.realworld.RealWorldAccessService;

import org.junit.jupiter.api.Test;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RealCommerceIsolationIntegrationTest
        extends IntegrationTestConfiguration {

    private UUID verifiedCustomer() {

        UUID id = createCustomer();

        jdbc.update("""
                UPDATE users
                SET email_verified_at = clock_timestamp(),
                    real_world_enrolled_at = clock_timestamp()
                WHERE id = ?
                """,
                id
        );

        return id;
    }

    private UUID realRestaurant() {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_restaurants (
                    id, name, city, active
                )
                VALUES (?, 'Test Kitchen', 'Meerut', TRUE)
                """,
                id
        );

        return id;
    }

    private UUID realOrder(
            UUID customer,
            UUID restaurant,
            long total
    ) {

        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO real_orders (
                    id,
                    customer_id,
                    restaurant_id,
                    total_paise,
                    idempotency_key,
                    request_hash
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                id,
                customer,
                restaurant,
                total,
                UUID.randomUUID().toString(),
                "a".repeat(64)
        );

        return id;
    }

    private int payment(
            UUID order,
            UUID customer,
            long amount
    ) {

        return jdbc.update("""
                INSERT INTO razorpay_test_payments (
                    order_id,
                    customer_id,
                    amount_paise
                )
                VALUES (?, ?, ?)
                """,
                order,
                customer,
                amount
        );
    }

    private Jwt token(UUID userId, String world, long version) {

        return Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(userId.toString())
                .claim("role", "CUSTOMER")
                .claim("world", world)
                .claim("av", version)
                .build();
    }

    private long version(UUID userId) {

        return jdbc.queryForObject(
                "SELECT auth_version FROM users WHERE id = ?",
                Long.class,
                userId
        );
    }

    @Test
    void realOrderNeverEntersVirtualDispatch() {

        transaction.executeWithoutResult(status -> {

            UUID order = realOrder(
                    verifiedCustomer(),
                    realRestaurant(),
                    25000
            );

            assertEquals(0, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM orders WHERE id = ?",
                    Integer.class,
                    order
            ));

            assertEquals(0, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM dispatch_jobs WHERE order_id = ?",
                    Integer.class,
                    order
            ));

            status.setRollbackOnly();
        });
    }

    @Test
    void correctRealPaymentIsAcceptedByDatabase() {

        transaction.executeWithoutResult(status -> {

            UUID customer = verifiedCustomer();

            UUID order = realOrder(
                    customer,
                    realRestaurant(),
                    25000
            );

            assertEquals(1, payment(order, customer, 25000));

            status.setRollbackOnly();
        });
    }

    @Test
    void wrongPaymentAmountIsRejected() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status -> {

                    UUID customer = verifiedCustomer();

                    UUID order = realOrder(
                            customer,
                            realRestaurant(),
                            25000
                    );

                    payment(order, customer, 100);
                })
        );
    }

    @Test
    void virtualOrderCannotUseRazorpay() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status -> {

                    UUID customer = createCustomer();

                    UUID order = createOrder(
                            customer,
                            createRestaurant(),
                            UUID.randomUUID().toString(),
                            false
                    );

                    payment(order, customer, 25000);
                })
        );
    }

    @Test
    void unverifiedAccountCannotCreateRealOrder() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> transaction.executeWithoutResult(status -> {

                    realOrder(
                            createCustomer(),
                            realRestaurant(),
                            25000
                    );
                })
        );
    }

    @Test
    void verifiedEnrolledAccountCanAccessRealWorld() {

        transaction.executeWithoutResult(status -> {

            UUID customer = verifiedCustomer();

            var access = new RealWorldAccessService(jdbc);

            assertEquals(
                    customer,
                    access.requireVerifiedCustomer(
                            token(customer, "REAL", version(customer))
                    )
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void virtualTokenCannotAccessRealWorld() {

        transaction.executeWithoutResult(status -> {

            UUID customer = verifiedCustomer();

            var access = new RealWorldAccessService(jdbc);

            assertThrows(
                    ResponseStatusException.class,
                    () -> access.requireVerifiedCustomer(
                            token(customer, "VIRTUAL", version(customer))
                    )
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void staleVersionAndUnverifiedAccountAreRejected() {

        transaction.executeWithoutResult(status -> {

            var access = new RealWorldAccessService(jdbc);

            UUID verified = verifiedCustomer();
            UUID unverified = createCustomer();

            assertThrows(
                    ResponseStatusException.class,
                    () -> access.requireVerifiedCustomer(
                            token(verified, "REAL", version(verified) + 1)
                    )
            );

            assertThrows(
                    ResponseStatusException.class,
                    () -> access.requireVerifiedCustomer(
                            token(unverified, "REAL", version(unverified))
                    )
            );

            status.setRollbackOnly();
        });
    }
}
