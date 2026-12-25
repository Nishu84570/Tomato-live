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
class ConcurrentOfferAcceptanceIntegrationTest {

    @Test
    void shouldHandleConcurrentAcceptanceOfSameOfferIdempotently()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(1)) {

            UUID orderId = fixture.createReadyOrder();

            var offer = fixture.awaitOffer(

                    orderId,

                    null,

                    25
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            offer.rider().id()
                    )
            );

            // Two parallel HTTP requests accept
            // the same rider offer.

            var results = fixture.raceAcceptances(

                    offer,

                    offer
            );

            // The existing backend supports idempotent
            // acceptance, so both requests may return
            // the same successful assignment.

            assertTrue(

                    results.get(0),

                    "First acceptance failed"
            );

            assertTrue(

                    results.get(1),

                    "Idempotent acceptance failed"
            );

            fixture.assertAcceptedExactlyOnce(

                    orderId,

                    offer.rider().id()
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            offer.rider().id()
                    ),

                    "Duplicate request reserved another slot"
            );

            // A third acceptance must also be harmless.

            assertTrue(fixture.accept(offer));

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            offer.rider().id()
                    )
            );

            fixture.deliver(offer);

            fixture.assertDelivered(

                    orderId,

                    offer.rider().id()
            );

            fixture.assertAllSlotsReleased();

            System.out.println(
                    "[PASS] Concurrent acceptance is idempotent"
            );

            System.out.println(
                    "[PASS] Exactly one accepted offer persisted"
            );
        }
    }

    @Test
    void shouldPreventSecondOrderWhileRiderCapacityIsExhausted()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(1)) {

            var rider = fixture.riders().getFirst();

            UUID firstOrder =
                    fixture.createReadyOrder();

            var firstOffer = fixture.awaitOffer(

                    firstOrder,

                    null,

                    25
            );

            assertTrue(
                    fixture.accept(firstOffer)
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(rider.id())
            );

            // The first order remains active while
            // another order becomes READY.

            UUID secondOrder =
                    fixture.createReadyOrder();

            fixture.awaitDispatchAttempt(secondOrder);

            fixture.waitAndCheck(

                    8,

                    () -> {

                        fixture.assertNoAssignment(
                                secondOrder
                        );

                        fixture.assertNoOffer(
                                secondOrder
                        );

                        assertEquals(

                                1,

                                fixture.occupiedSlots(
                                        rider.id()
                                )
                        );

                        assertEquals(

                                1,

                                fixture.number("""
                                        SELECT COUNT(*)
                                        FROM orders
                                        WHERE rider_id = ?
                                          AND status IN (
                                            'READY',
                                            'PICKED_UP'
                                          )
                                        """, rider.id())
                        );
                    }
            );

            System.out.println(
                    "[PASS] Full-capacity rider received no second offer"
            );

            // Complete the first delivery.
            // Dispatch should automatically reuse the rider.

            fixture.deliver(firstOffer);

            fixture.assertDelivered(

                    firstOrder,

                    rider.id()
            );

            var secondOffer = fixture.awaitOffer(

                    secondOrder,

                    null,

                    25
            );

            assertEquals(

                    rider.id(),

                    secondOffer.rider().id()
            );

            fixture.acceptAndDeliver(secondOffer);

            fixture.assertDelivered(

                    secondOrder,

                    rider.id()
            );

            fixture.assertAllSlotsReleased();

            // Historical database check:
            // Both assignment intervals must not overlap.

            assertEquals(

                    0,

                    fixture.number("""
                            SELECT COUNT(*)
                            FROM orders first_order
                            JOIN orders second_order
                              ON first_order.rider_id =
                                 second_order.rider_id
                            WHERE first_order.id = ?
                              AND second_order.id = ?
                              AND first_order.assigned_at <
                                  second_order.delivered_at
                              AND second_order.assigned_at <
                                  first_order.delivered_at
                            """, firstOrder, secondOrder)
            );

            System.out.println(
                    "[PASS] Rider capacity never exceeded"
            );

            System.out.println(
                    "[PASS] Rider reused after capacity release"
            );

            System.out.println(
                    "[PASS] Historical assignments do not overlap"
            );
        }
    }
}