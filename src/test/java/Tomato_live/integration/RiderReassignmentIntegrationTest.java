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
class RiderReassignmentIntegrationTest {

    @Test
    void shouldReassignOrderAfterRiderRejection()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(2)) {

            UUID orderId = fixture.createReadyOrder();

            var first = fixture.awaitOffer(

                    orderId,

                    null,

                    25
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            first.rider().id()
                    )
            );

            fixture.assertNoAssignment(orderId);

            fixture.reject(first);

            assertEquals(

                    "REJECTED",

                    fixture.offerStatus(

                            first.offer().offerId()
                    )
            );

            assertEquals(

                    0,

                    fixture.occupiedSlots(

                            first.rider().id()
                    )
            );

            // Repeated rejection should be idempotent.

            fixture.reject(first);

            assertEquals(

                    0,

                    fixture.occupiedSlots(

                            first.rider().id()
                    ),

                    "Repeated rejection must not release capacity twice"
            );

            var second = fixture.awaitOffer(

                    orderId,

                    first.rider().id(),

                    25
            );

            assertNotEquals(

                    first.rider().id(),

                    second.rider().id()
            );

            assertNotEquals(

                    first.offer().offerId(),

                    second.offer().offerId()
            );

            assertFalse(

                    fixture.accept(first),

                    "Rejected offer must not become accepted"
            );

            assertTrue(

                    fixture.accept(second)
            );

            fixture.assertAcceptedExactlyOnce(

                    orderId,

                    second.rider().id()
            );

            assertEquals(

                    0,

                    fixture.occupiedSlots(

                            first.rider().id()
                    )
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            second.rider().id()
                    )
            );

            assertTrue(

                    fixture.number("""
                            SELECT attempt_count
                            FROM dispatch_jobs
                            WHERE order_id = ?
                            """, orderId) >= 2,

                    "Expected at least two dispatch attempts"
            );

            fixture.deliver(second);

            fixture.assertDelivered(

                    orderId,

                    second.rider().id()
            );

            fixture.assertAllSlotsReleased();

            System.out.println(
                    "[PASS] Rider rejection persisted"
            );

            System.out.println(
                    "[PASS] Repeated rejection is idempotent"
            );

            System.out.println(
                    "[PASS] Order reassigned successfully"
            );
        }
    }
}