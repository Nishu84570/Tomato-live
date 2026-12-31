package Tomato_live.integration;

import org.flywaydb.core.Flyway;

import org.junit.jupiter.api.BeforeAll;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

public abstract class IntegrationTestConfiguration {

    protected static JdbcTemplate jdbc;

    protected static TransactionTemplate transaction;

    @BeforeAll
    static void initializeDatabase() {

        String url = System.getenv("TEST_DB_URL");

        String username = System.getenv("TEST_DB_USERNAME");

        String password = System.getenv("TEST_DB_PASSWORD");

        if (url == null || username == null || password == null) {

            throw new IllegalStateException(
                    "Dedicated integration test database configuration is required"
            );
        }

        // Never run integration tests against the normal database.

        if (!url.matches(
                "jdbc:postgresql://[^/]+/tomato_test(\\?.*)?"
        )) {

            throw new IllegalStateException(
                    "Integration tests require the tomato_test database"
            );
        }

        DriverManagerDataSource dataSource =
                new DriverManagerDataSource();

        dataSource.setDriverClassName(
                "org.postgresql.Driver"
        );

        dataSource.setUrl(url);

        dataSource.setUsername(username);

        dataSource.setPassword(password);

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load()
                .migrate();

        jdbc = new JdbcTemplate(dataSource);

        transaction = new TransactionTemplate(
                new DataSourceTransactionManager(dataSource)
        );

        transaction.setTimeout(15);
    }

    // Create isolated test users.

    protected String fixtureAccountWorld(String role) {
        return "VIRTUAL";
    }

    protected UUID createUser(String role) {

        UUID id = UUID.randomUUID();

        jdbc.update(
                """
                INSERT INTO users (
                    id, name, email, password, role, enabled, account_world
                )
                VALUES (?, ?, ?, ?, ?, TRUE, ?)
                """,
                id,
                "Integration Test " + role,
                "integration-" + id + "@tomato.invalid",
                "not-a-login-password",
                role,
                fixtureAccountWorld(role)
        );

        return id;
    }

    protected UUID createCustomer() {

        UUID id = createUser("CUSTOMER");

        jdbc.update(
                """
                INSERT INTO customer_profiles (
                    user_id, default_lat, default_lng
                )
                VALUES (?, 28.9845, 77.7064)
                """,
                id
        );

        return id;
    }

    protected UUID createRestaurant() {

        UUID id = createUser("RESTAURANT");

        jdbc.update(
                """
                INSERT INTO restaurant_profiles (
                    user_id, lat, lng, default_prep_seconds,
                    accepting_orders, auto_managed
                )
                VALUES (?, 28.9845, 77.7064, 60, TRUE, FALSE)
                """,
                id
        );

        return id;
    }

    protected UUID createRider(int capacity) {

        UUID id = createUser("RIDER");

        jdbc.update(
                """
                INSERT INTO rider_profiles (
                    user_id, capacity, occupied_slots, available
                )
                VALUES (?, ?, 0, TRUE)
                """,
                id,
                capacity
        );

        return id;
    }

    protected UUID createOrder(
            UUID customerId,
            UUID restaurantId,
            String idempotencyKey,
            boolean ready
    ) {

        UUID orderId = UUID.randomUUID();

        jdbc.update(
                """
                INSERT INTO orders (
                    id, customer_id, restaurant_id,
                    status, payment_status,
                    total, description,
                    idempotency_key, request_hash,
                    pickup_lat, pickup_lng,
                    delivery_lat, delivery_lng,
                    auto_managed, created_at, updated_at
                )
                VALUES (
                    ?, ?, ?, ?, ?,
                    250.00, 'Integration test order',
                    ?, ?,
                    28.9845, 77.7064,
                    28.9900, 77.7100,
                    FALSE, NOW(), NOW()
                )
                """,
                orderId,
                customerId,
                restaurantId,
                ready ? "READY" : "PLACED",
                ready ? "SUCCEEDED" : "PENDING",
                idempotencyKey,
                "a".repeat(64)
        );

        return orderId;
    }

    // Start concurrent tasks together.

    protected <T> List<T> runConcurrently(
            List<Callable<T>> tasks
    ) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(tasks.size());

        CountDownLatch ready =
                new CountDownLatch(tasks.size());

        CountDownLatch start =
                new CountDownLatch(1);

        List<Future<T>> futures = new ArrayList<>();

        try {

            for (Callable<T> task : tasks) {

                futures.add(executor.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new TimeoutException(
                                "Concurrent start timed out"
                        );
                    }

                    return task.call();
                }));
            }

            if (!ready.await(10, TimeUnit.SECONDS)) {

                throw new TimeoutException(
                        "Workers did not become ready"
                );
            }

            start.countDown();

            List<T> results = new ArrayList<>();

            for (Future<T> future : futures) {

                results.add(
                        future.get(20, TimeUnit.SECONDS)
                );
            }

            return results;

        } finally {

            start.countDown();

            executor.shutdownNow();

            executor.awaitTermination(
                    20,
                    TimeUnit.SECONDS
            );
        }
    }
}