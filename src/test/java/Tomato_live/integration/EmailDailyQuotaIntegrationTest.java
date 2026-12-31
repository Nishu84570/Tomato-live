package Tomato_live.integration;

import Tomato_live.email.EmailDailyQuota;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EmailDailyQuotaIntegrationTest
        extends IntegrationTestConfiguration {

    private String originalReservations;

    @BeforeEach
    void prepareQuota() {

        originalReservations = jdbc.queryForObject("""
                SELECT reservations::text
                FROM email_send_budget
                WHERE id = 1
                """,
                String.class
        );

        jdbc.update("""
                UPDATE email_send_budget
                SET reservations = ARRAY[]::TIMESTAMPTZ[]
                WHERE id = 1
                """);
    }

    @AfterEach
    void restoreQuota() {

        if (originalReservations != null) {

            jdbc.update("""
                    UPDATE email_send_budget
                    SET reservations = CAST(? AS TIMESTAMPTZ[])
                    WHERE id = 1
                    """,
                    originalReservations
            );
        }
    }

    @Test
    void quotaRejectsRequestsAfterLimit() {

        EmailDailyQuota quota =
                new EmailDailyQuota(jdbc, 2);

        assertTrue(quota.hasCapacity());

        assertTrue(quota.tryReserve());
        assertTrue(quota.tryReserve());

        assertFalse(quota.tryReserve());
        assertFalse(quota.hasCapacity());
    }

    @Test
    void expiredReservationsRecoverCapacity() {

        jdbc.update("""
                UPDATE email_send_budget
                SET reservations = ARRAY[
                    clock_timestamp() - INTERVAL '25 hours'
                ]
                WHERE id = 1
                """);

        EmailDailyQuota quota =
                new EmailDailyQuota(jdbc, 1);

        assertTrue(quota.hasCapacity());
        assertTrue(quota.tryReserve());
        assertFalse(quota.tryReserve());
    }

    @Test
    void concurrentWorkersCannotExceedQuota()
            throws Exception {

        EmailDailyQuota quota =
                new EmailDailyQuota(jdbc, 1);

        List<Boolean> results = runConcurrently(
                List.of(
                        quota::tryReserve,
                        quota::tryReserve
                )
        );

        assertEquals(
                1L,
                results.stream()
                        .filter(Boolean::booleanValue)
                        .count()
        );
    }
}