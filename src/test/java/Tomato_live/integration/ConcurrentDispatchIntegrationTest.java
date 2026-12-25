package Tomato_live.integration;

import org.junit.jupiter.api.Test;

import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrentDispatchIntegrationTest
        extends IntegrationTestConfiguration {

    @Test
    void shouldPreventTwoPendingOffersForSameOrder() {

        UUID order = newReadyOrder();

        UUID firstRider = createRider(2);

        UUID secondRider = createRider(2);

        insertOffer(order, firstRider);

        assertThrows(
                DuplicateKeyException.class,
                () -> insertOffer(order, secondRider)
        );

        assertEquals(1L, countActiveOffers(order));
    }

    @Test
    void shouldPreventConcurrentDuplicateOffers()
            throws Exception {

        UUID order = newReadyOrder();

        UUID firstRider = createRider(2);

        UUID secondRider = createRider(2);

        List<Boolean> results = runConcurrently(
                List.of(
                        offerTask(order, firstRider),
                        offerTask(order, secondRider)
                )
        );

        assertEquals(
                1L,
                results.stream()
                        .filter(Boolean.TRUE::equals)
                        .count()
        );

        assertEquals(1L, countActiveOffers(order));
    }

    @Test
    void shouldAllowNewOfferAfterRejection() {

        UUID order = newReadyOrder();

        UUID firstRider = createRider(2);

        UUID secondRider = createRider(2);

        UUID offer = insertOffer(order, firstRider);

        jdbc.update(
                """
                UPDATE rider_offers
                SET status = 'REJECTED',
                    responded_at = clock_timestamp()
                WHERE id = ?
                """,
                offer
        );

        insertOffer(order, secondRider);

        assertEquals(1L, countActiveOffers(order));

        assertEquals(
                2L,
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)
                        FROM rider_offers
                        WHERE order_id = ?
                        """,
                        Long.class,
                        order
                )
        );
    }

    @Test
    void shouldPreventNewOfferAfterAcceptance() {

        UUID order = newReadyOrder();

        UUID firstRider = createRider(2);

        UUID secondRider = createRider(2);

        UUID offer = insertOffer(order, firstRider);

        jdbc.update(
                """
                UPDATE rider_offers
                SET status = 'ACCEPTED',
                    responded_at = clock_timestamp()
                WHERE id = ?
                """,
                offer
        );

        assertThrows(
                DuplicateKeyException.class,
                () -> insertOffer(order, secondRider)
        );

        assertEquals(1L, countActiveOffers(order));
    }

    @Test
    void shouldPreventConcurrentRiderAssignment()
            throws Exception {

        UUID order = newReadyOrder();

        UUID firstRider = createRider(2);

        UUID secondRider = createRider(2);

        List<Boolean> results = runConcurrently(
                List.of(
                        () -> assignRider(order, firstRider),
                        () -> assignRider(order, secondRider)
                )
        );

        assertEquals(
                1L,
                results.stream()
                        .filter(Boolean.TRUE::equals)
                        .count()
        );

        UUID assignedRider = jdbc.queryForObject(
                """
                SELECT rider_id
                FROM orders
                WHERE id = ?
                """,
                UUID.class,
                order
        );

        assertTrue(
                firstRider.equals(assignedRider)
                        || secondRider.equals(assignedRider)
        );
    }

    @Test
    void shouldAllowOnlyOneDispatchJobPerOrder() {

        UUID order = newReadyOrder();

        assertEquals(1, enqueue(order));

        assertEquals(0, enqueue(order));

        assertEquals(
                1L,
                jdbc.queryForObject(
                        """
                        SELECT COUNT(*)
                        FROM dispatch_jobs
                        WHERE order_id = ?
                        """,
                        Long.class,
                        order
                )
        );
    }

    private int enqueue(UUID orderId) {

        return jdbc.update(
                """
                INSERT INTO dispatch_jobs (
                    order_id,
                    created_at,
                    next_attempt_at,
                    attempt_count
                )
                VALUES (
                    ?, NOW(), NOW(), 0
                )
                ON CONFLICT (order_id)
                DO NOTHING
                """,
                orderId
        );
    }

    private boolean assignRider(
            UUID order,
            UUID rider
    ) {

        return Boolean.TRUE.equals(
                transaction.execute(status -> {

                    UUID currentRider = jdbc.queryForObject(
                            """
                            SELECT rider_id
                            FROM orders
                            WHERE id = ?
                            FOR UPDATE
                            """,
                            UUID.class,
                            order
                    );

                    if (currentRider != null) {
                        return false;
                    }

                    return jdbc.update(
                            """
                            UPDATE orders
                            SET rider_id = ?,
                                assigned_at = clock_timestamp(),
                                updated_at = clock_timestamp(),
                                version = version + 1
                            WHERE id = ?
                              AND status = 'READY'
                              AND rider_id IS NULL
                            """,
                            rider,
                            order
                    ) == 1;
                })
        );
    }

    private Callable<Boolean> offerTask(
            UUID order,
            UUID rider
    ) {

        return () -> {

            try {

                insertOffer(order, rider);

                return true;

            } catch (DuplicateKeyException exception) {

                return false;
            }
        };
    }

    private UUID insertOffer(
            UUID order,
            UUID rider
    ) {

        UUID offer = UUID.randomUUID();

        jdbc.update(
                """
                INSERT INTO rider_offers (
                    id,
                    order_id,
                    rider_id,
                    status,
                    created_at,
                    expires_at
                )
                VALUES (
                    ?, ?, ?, 'PENDING',
                    NOW(),
                    NOW() + INTERVAL '30 seconds'
                )
                """,
                offer,
                order,
                rider
        );

        return offer;
    }

    private long countActiveOffers(UUID order) {

        return jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM rider_offers
                WHERE order_id = ?
                  AND status IN ('PENDING', 'ACCEPTED')
                """,
                Long.class,
                order
        );
    }

    private UUID newReadyOrder() {

        return createOrder(
                createCustomer(),
                createRestaurant(),
                UUID.randomUUID().toString(),
                true
        );
    }
}