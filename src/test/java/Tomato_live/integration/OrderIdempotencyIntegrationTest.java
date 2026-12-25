package Tomato_live.integration;

import org.junit.jupiter.api.Test;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

class OrderIdempotencyIntegrationTest
        extends IntegrationTestConfiguration {

    @Test
    void shouldPersistOrderSuccessfully() {

        UUID customer = createCustomer();

        UUID restaurant = createRestaurant();

        UUID orderId = createOrder(
                customer,
                restaurant,
                UUID.randomUUID().toString(),
                false
        );

        String status = jdbc.queryForObject(
                "SELECT status FROM orders WHERE id = ?",
                String.class,
                orderId
        );

        assertEquals("PLACED", status);
    }

    @Test
    void shouldRejectDuplicateIdempotencyKey() {

        UUID customer = createCustomer();

        UUID restaurant = createRestaurant();

        String key = UUID.randomUUID().toString();

        createOrder(customer, restaurant, key, false);

        assertThrows(
                DuplicateKeyException.class,
                () -> createOrder(
                        customer,
                        restaurant,
                        key,
                        false
                )
        );

        assertEquals(1L, countOrders(customer, key));
    }

    @Test
    void shouldAllowSameKeyForDifferentCustomers() {

        UUID firstCustomer = createCustomer();

        UUID secondCustomer = createCustomer();

        UUID restaurant = createRestaurant();

        String key = UUID.randomUUID().toString();

        UUID firstOrder = createOrder(
                firstCustomer,
                restaurant,
                key,
                false
        );

        UUID secondOrder = createOrder(
                secondCustomer,
                restaurant,
                key,
                false
        );

        assertNotEquals(firstOrder, secondOrder);

        assertEquals(1L, countOrders(firstCustomer, key));

        assertEquals(1L, countOrders(secondCustomer, key));
    }

    @Test
    void shouldPreventConcurrentDuplicateOrders()
            throws Exception {

        UUID customer = createCustomer();

        UUID restaurant = createRestaurant();

        String key = UUID.randomUUID().toString();

        Callable<Boolean> createRequest = () -> {

            try {

                createOrder(
                        customer,
                        restaurant,
                        key,
                        false
                );

                return true;

            } catch (DuplicateKeyException exception) {

                return false;
            }
        };

        List<Boolean> results = runConcurrently(
                List.of(createRequest, createRequest)
        );

        long successfulRequests = results.stream()
                .filter(Boolean.TRUE::equals)
                .count();

        assertEquals(1L, successfulRequests);

        assertEquals(1L, countOrders(customer, key));
    }

    @Test
    void shouldPreventAcceptanceWithoutPayment() {

        UUID customer = createCustomer();

        UUID restaurant = createRestaurant();

        UUID order = createOrder(
                customer,
                restaurant,
                UUID.randomUUID().toString(),
                false
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbc.update(
                        """
                        UPDATE orders
                        SET status = 'ACCEPTED'
                        WHERE id = ?
                        """,
                        order
                )
        );

        assertEquals(
                "PLACED",
                jdbc.queryForObject(
                        "SELECT status FROM orders WHERE id = ?",
                        String.class,
                        order
                )
        );
    }

    private long countOrders(
            UUID customerId,
            String key
    ) {

        return jdbc.queryForObject(
                """
                SELECT COUNT(*)
                FROM orders
                WHERE customer_id = ?
                  AND idempotency_key = ?
                """,
                Long.class,
                customerId,
                key
        );
    }
}