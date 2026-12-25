package Tomato_live.support;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DelayClassificationServiceCoverageTest {

    private static final Instant NOW =
            Instant.parse("2026-12-22T10:00:00Z");

    private final UUID orderId = UUID.randomUUID();

    private final DelayClassificationService service =
            new DelayClassificationService();

    @Test
    void shouldIdentifyPendingPayment() {

        assertReason(

                facts(
                        OrderStatus.PLACED,
                        PaymentStatus.PENDING,
                        false, null,
                        null, null, null, null
                ),

                DelayReason.AWAITING_PAYMENT,

                false
        );
    }

    @Test
    void shouldPrioritizeDeliveredAndCancelledStatuses() {

        assertReason(

                facts(
                        OrderStatus.DELIVERED,
                        PaymentStatus.PENDING,
                        false, null,
                        null, null, null, null
                ),

                DelayReason.DELIVERED,

                false
        );

        assertReason(

                facts(
                        OrderStatus.CANCELLED,
                        PaymentStatus.PENDING,
                        false, null,
                        null, null, null, null
                ),

                DelayReason.CANCELLED,

                false
        );
    }

    @Test
    void shouldNotReportRestaurantDelayBeforeThreshold() {

        assertReason(

                facts(
                        OrderStatus.PLACED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(119),
                        null, null, null
                ),

                DelayReason.RESTAURANT_ACCEPTANCE_PENDING,

                false
        );
    }

    @Test
    void shouldDetectRestaurantDelayAtThreshold() {

        assertReason(

                facts(
                        OrderStatus.PLACED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(120),
                        null, null, null
                ),

                DelayReason.RESTAURANT_ACCEPTANCE_DELAY,

                true
        );
    }

    @Test
    void shouldNotInventDelayWhenPaymentTimestampMissing() {

        assertReason(

                facts(
                        OrderStatus.PLACED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        null, null, null, null
                ),

                DelayReason.RESTAURANT_ACCEPTANCE_PENDING,

                false
        );
    }

    @Test
    void shouldHandleFuturePaymentTimestampSafely() {

        assertReason(

                facts(
                        OrderStatus.PLACED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.plusSeconds(30),
                        null, null, null
                ),

                DelayReason.RESTAURANT_ACCEPTANCE_PENDING,

                false
        );
    }

    @Test
    void shouldIdentifyMissingPreparationDeadline() {

        assertReason(

                facts(
                        OrderStatus.ACCEPTED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(300),
                        null, null, null
                ),

                DelayReason.INSUFFICIENT_DATA,

                false
        );
    }

    @Test
    void shouldIdentifyPreparationInProgress() {

        assertReason(

                facts(
                        OrderStatus.ACCEPTED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(300),
                        null, null, NOW
                ),

                DelayReason.PREPARATION_IN_PROGRESS,

                false
        );
    }

    @Test
    void shouldIdentifyOverduePreparation() {

        assertReason(

                facts(
                        OrderStatus.ACCEPTED,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(900),
                        null, null, NOW.minusSeconds(1)
                ),

                DelayReason.PREPARATION_OVERDUE,

                true
        );
    }

    @Test
    void shouldDetectDispatchDelayAtExactBoundary() {

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(59),
                        null, null
                ),

                DelayReason.DISPATCH_IN_PROGRESS,

                false
        );

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        false, null,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(60),
                        null, null
                ),

                DelayReason.RIDER_ASSIGNMENT_DELAY,

                true
        );
    }

    @Test
    void shouldIdentifyUnknownRiderLocationWithoutClaimingDelay() {

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        true, null,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(700),
                        null, null
                ),

                DelayReason.RIDER_LOCATION_UNAVAILABLE,

                false
        );
    }

    @Test
    void shouldIdentifyOfflineRiderConnectivityProblem() {

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        true, false,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(90),
                        null, null
                ),

                DelayReason.RIDER_OFFLINE,

                true
        );
    }

    @Test
    void shouldDetectPickupDelayAtExactBoundary() {

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        true, true,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(599),
                        null, null
                ),

                DelayReason.AWAITING_PICKUP,

                false
        );

        assertReason(

                facts(
                        OrderStatus.READY,
                        PaymentStatus.SUCCEEDED,
                        true, true,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(600),
                        null, null
                ),

                DelayReason.PICKUP_DELAY,

                true
        );
    }

    @Test
    void shouldNotInventCauseWhenDeliveryLocationMissing() {

        assertReason(

                facts(
                        OrderStatus.PICKED_UP,
                        PaymentStatus.SUCCEEDED,
                        true, null,
                        NOW.minusSeconds(3600),
                        NOW.minusSeconds(3000),
                        NOW.minusSeconds(2800),
                        null
                ),

                DelayReason.RIDER_LOCATION_UNAVAILABLE,

                false
        );
    }

    @Test
    void shouldIdentifyOfflineRiderDuringDelivery() {

        assertReason(

                facts(
                        OrderStatus.PICKED_UP,
                        PaymentStatus.SUCCEEDED,
                        true, false,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(600),
                        NOW.minusSeconds(300),
                        null
                ),

                DelayReason.RIDER_OFFLINE,

                true
        );
    }

    @Test
    void shouldIdentifyDeliveryDelayAtExactBoundary() {

        assertReason(

                facts(
                        OrderStatus.PICKED_UP,
                        PaymentStatus.SUCCEEDED,
                        true, true,
                        NOW.minusSeconds(3600),
                        NOW.minusSeconds(3000),
                        NOW.minusSeconds(2699),
                        null
                ),

                DelayReason.OUT_FOR_DELIVERY,

                false
        );

        var assessment = service.classify(

                facts(
                        OrderStatus.PICKED_UP,
                        PaymentStatus.SUCCEEDED,
                        true, true,
                        NOW.minusSeconds(3600),
                        NOW.minusSeconds(3000),
                        NOW.minusSeconds(2700),
                        null
                )
        );

        assertEquals(

                DelayReason.DELIVERY_TAKING_LONGER,

                assessment.reason()
        );

        assertTrue(assessment.delayDetected());

        assertTrue(

                assessment.evidence()

                        .contains("exact cause is not confirmed")
        );
    }

    @Test
    void shouldHandleMissingPickupTimestamp() {

        assertReason(

                facts(
                        OrderStatus.PICKED_UP,
                        PaymentStatus.SUCCEEDED,
                        true, true,
                        NOW.minusSeconds(900),
                        NOW.minusSeconds(600),
                        null, null
                ),

                DelayReason.OUT_FOR_DELIVERY,

                false
        );
    }

    private void assertReason(

            OrderSupportTools.OrderFacts facts,

            DelayReason expected,

            boolean expectedDelay

    ) {

        var result = service.classify(facts);

        assertEquals(expected, result.reason());

        assertEquals(expectedDelay, result.delayDetected());

        assertEquals(NOW, result.observedAt());

        assertNotNull(result.evidence());

        assertFalse(result.evidence().isBlank());
    }

    private OrderSupportTools.OrderFacts facts(

            OrderStatus status,

            PaymentStatus payment,

            boolean assigned,

            Boolean online,

            Instant paidAt,

            Instant readyAt,

            Instant pickedUpAt,

            Instant dueAt

    ) {

        return new OrderSupportTools.OrderFacts(

                orderId,

                status,

                payment,

                null,

                null,

                assigned,

                online,

                NOW.minusSeconds(7200),

                paidAt,

                null,

                readyAt,

                pickedUpAt,

                dueAt,

                NOW
        );
    }
}