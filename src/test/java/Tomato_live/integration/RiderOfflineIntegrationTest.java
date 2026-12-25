package Tomato_live.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "DISPATCH_RESILIENCE_ENABLED",
        matches = "true"
)
@Timeout(240)
class RiderOfflineIntegrationTest {

    @Test
    void shouldExcludeSilentRiderAndRestoreEligibilityAfterHeartbeat()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(1)) {

            var rider = fixture.riders().getFirst();

            assertEquals(

                    0,

                    fixture.occupiedSlots(rider.id())
            );

            // Verify rider eligibility before going offline.

            UUID initialOrder =
                    fixture.createReadyOrder();

            var initialOffer =
                    fixture.awaitOffer(

                            initialOrder,

                            null,

                            25
                    );

            assertEquals(

                    rider.id(),

                    initialOffer.rider().id()
            );

            fixture.acceptAndDeliver(initialOffer);

            fixture.assertDelivered(

                    initialOrder,

                    rider.id()
            );

            fixture.assertAllSlotsReleased();

            // Send one final heartbeat.

            fixture.heartbeatAll();

            // Stop sending any further rider location pings.

            fixture.disableHeartbeat();

            System.out.println(
                    "Waiting 65 seconds for rider to become offline..."
            );

            Thread.sleep(65_000);

            UUID waitingOrder =
                    fixture.createReadyOrder();

            // Verify the asynchronous worker has actually
            // attempted dispatch before checking the outcome.

            fixture.awaitDispatchAttempt(waitingOrder);

            System.out.println(
                    "Verifying offline rider is excluded..."
            );

            fixture.waitAndCheck(

                    8,

                    () -> {

                        fixture.assertNoAssignment(
                                waitingOrder
                        );

                        fixture.assertNoOffer(
                                waitingOrder
                        );

                        assertEquals(

                                0,

                                fixture.occupiedSlots(
                                        rider.id()
                                )
                        );
                    }
            );

            assertEquals(

                    1,

                    fixture.number("""
                            SELECT COUNT(*)
                            FROM dispatch_jobs
                            WHERE order_id = ?
                              AND completed_at IS NULL
                            """, waitingOrder)
            );

            System.out.println(
                    "[PASS] Offline rider received no offer"
            );

            // Restore heartbeat without changing the database.

            fixture.enableHeartbeat();

            System.out.println(
                    "Rider heartbeat restored..."
            );

            var recoveredOffer =
                    fixture.awaitOffer(

                            waitingOrder,

                            null,

                            25
                    );

            assertEquals(

                    rider.id(),

                    recoveredOffer.rider().id()
            );

            fixture.acceptAndDeliver(recoveredOffer);

            fixture.assertDelivered(

                    waitingOrder,

                    rider.id()
            );

            fixture.assertAllSlotsReleased();

            System.out.println(
                    "[PASS] Rider became eligible after heartbeat"
            );

            System.out.println(
                    "[PASS] Waiting order automatically dispatched"
            );
        }
    }
}