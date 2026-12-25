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
class LateOfferAcceptanceIntegrationTest {

    @Test
    void shouldRejectExpiredOfferDuringConcurrentReassignment()
            throws Exception {

        try (DispatchResilienceFixture fixture =
                     new DispatchResilienceFixture(2)) {

            UUID orderId = fixture.createReadyOrder();

            var expiredOffer = fixture.awaitOffer(

                    orderId,

                    null,

                    25
            );

            System.out.println(
                    "Waiting for first offer to expire..."
            );

            fixture.awaitExpired(expiredOffer);

            assertEquals(

                    "EXPIRED",

                    fixture.offerStatus(

                            expiredOffer.offer().offerId()
                    )
            );

            var validOffer = fixture.awaitOffer(

                    orderId,

                    expiredOffer.rider().id(),

                    25
            );

            assertNotEquals(

                    expiredOffer.rider().id(),

                    validOffer.rider().id()
            );

            System.out.println(
                    "Sending expired and valid acceptance concurrently..."
            );

            var results = fixture.raceAcceptances(

                    expiredOffer,

                    validOffer
            );

            assertFalse(

                    results.get(0),

                    "Expired offer must not be accepted"
            );

            assertTrue(

                    results.get(1),

                    "Valid offer must be accepted"
            );

            assertEquals(

                    "EXPIRED",

                    fixture.offerStatus(

                            expiredOffer.offer().offerId()
                    )
            );

            assertEquals(

                    "ACCEPTED",

                    fixture.offerStatus(

                            validOffer.offer().offerId()
                    )
            );

            fixture.assertAcceptedExactlyOnce(

                    orderId,

                    validOffer.rider().id()
            );

            assertEquals(

                    0,

                    fixture.occupiedSlots(

                            expiredOffer.rider().id()
                    )
            );

            assertEquals(

                    1,

                    fixture.occupiedSlots(

                            validOffer.rider().id()
                    )
            );

            fixture.deliver(validOffer);

            // A stale acceptance must remain rejected
            // even after successful delivery.

            assertFalse(

                    fixture.accept(expiredOffer),

                    "Expired offer cannot override delivery"
            );

            fixture.assertDelivered(

                    orderId,

                    validOffer.rider().id()
            );

            fixture.assertAllSlotsReleased();

            System.out.println(
                    "[PASS] Concurrent stale acceptance rejected"
            );

            System.out.println(
                    "[PASS] Valid rider retained exclusive assignment"
            );
        }
    }
}