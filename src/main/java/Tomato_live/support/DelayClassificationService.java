package Tomato_live.support;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;


@Service
public class DelayClassificationService {

    // Initial operational thresholds.

    private static final long RESTAURANT_ACCEPTANCE_LIMIT = 120;

    private static final long RIDER_ASSIGNMENT_LIMIT = 60;

    private static final long PICKUP_LIMIT = 600;

    private static final long DELIVERY_LIMIT = 2700;


    // =====================================================
    // CLASSIFY CURRENT ORDER CONDITION
    // =====================================================

    public DelayAssessment classify(

            OrderSupportTools.OrderFacts facts

    ) {

        Instant now = facts.observedAt();


        if (facts.status() == OrderStatus.DELIVERED) {

            return result(

                    DelayReason.DELIVERED,

                    false,

                    "The order is marked as delivered.",

                    now
            );
        }


        if (facts.status() == OrderStatus.CANCELLED) {

            return result(

                    DelayReason.CANCELLED,

                    false,

                    "The order has been cancelled.",

                    now
            );
        }


        if (facts.paymentStatus() == PaymentStatus.PENDING) {

            return result(

                    DelayReason.AWAITING_PAYMENT,

                    false,

                    "Order payment is still pending.",

                    now
            );
        }


        return switch (facts.status()) {

            case PLACED -> classifyPlaced(facts, now);

            case ACCEPTED -> classifyPreparation(facts, now);

            case READY -> classifyReady(facts, now);

            case PICKED_UP -> classifyDelivery(facts, now);

            default -> result(

                    DelayReason.INSUFFICIENT_DATA,

                    false,

                    "An operational delay cannot be determined.",

                    now
            );
        };
    }


    // =====================================================
    // RESTAURANT ACCEPTANCE
    // =====================================================

    private DelayAssessment classifyPlaced(

            OrderSupportTools.OrderFacts facts,

            Instant now

    ) {

        long waitingSeconds = elapsedSeconds(

                facts.paidAt(),

                now
        );


        if (waitingSeconds >= RESTAURANT_ACCEPTANCE_LIMIT) {

            return result(

                    DelayReason.RESTAURANT_ACCEPTANCE_DELAY,

                    true,

                    "Payment succeeded, but the restaurant has not accepted the order for "

                            + waitingSeconds

                            + " seconds.",

                    now
            );
        }


        return result(

                DelayReason.RESTAURANT_ACCEPTANCE_PENDING,

                false,

                "Payment succeeded. Restaurant acceptance is pending.",

                now
        );
    }


    // =====================================================
    // KITCHEN PREPARATION
    // =====================================================

    private DelayAssessment classifyPreparation(

            OrderSupportTools.OrderFacts facts,

            Instant now

    ) {

        Instant dueAt = facts.preparationDueAt();


        if (dueAt == null) {

            return result(

                    DelayReason.INSUFFICIENT_DATA,

                    false,

                    "The restaurant accepted the order, but no preparation deadline is available.",

                    now
            );
        }


        if (now.isAfter(dueAt)) {

            long overdueSeconds = elapsedSeconds(

                    dueAt,

                    now
            );


            return result(

                    DelayReason.PREPARATION_OVERDUE,

                    true,

                    "Food preparation exceeded its expected deadline by "

                            + overdueSeconds

                            + " seconds.",

                    now
            );
        }


        return result(

                DelayReason.PREPARATION_IN_PROGRESS,

                false,

                "The restaurant accepted the order and its preparation deadline has not passed.",

                now
        );
    }


    // =====================================================
    // READY ORDER AND RIDER ASSIGNMENT
    // =====================================================

    private DelayAssessment classifyReady(

            OrderSupportTools.OrderFacts facts,

            Instant now

    ) {

        long readySeconds = elapsedSeconds(

                facts.readyAt(),

                now
        );


        if (!facts.riderAssigned()) {

            if (readySeconds >= RIDER_ASSIGNMENT_LIMIT) {

                return result(

                        DelayReason.RIDER_ASSIGNMENT_DELAY,

                        true,

                        "Food has been ready for "

                                + readySeconds

                                + " seconds without a confirmed rider assignment.",

                        now
                );
            }


            return result(

                    DelayReason.DISPATCH_IN_PROGRESS,

                    false,

                    "Food is ready and the rider assignment is pending.",

                    now
            );
        }


        DelayAssessment connectivity =

                classifyRiderConnectivity(facts, now);


        if (connectivity != null) {

            return connectivity;
        }


        if (readySeconds >= PICKUP_LIMIT) {

            return result(

                    DelayReason.PICKUP_DELAY,

                    true,

                    "Food has been ready for "

                            + readySeconds

                            + " seconds, but pickup is still pending.",

                    now
            );
        }


        return result(

                DelayReason.AWAITING_PICKUP,

                false,

                "A rider has been assigned. Food pickup is pending.",

                now
        );
    }


    // =====================================================
    // DELIVERY CLASSIFICATION
    // =====================================================

    private DelayAssessment classifyDelivery(

            OrderSupportTools.OrderFacts facts,

            Instant now

    ) {

        DelayAssessment connectivity =

                classifyRiderConnectivity(facts, now);


        if (connectivity != null) {

            return connectivity;
        }


        long deliverySeconds = elapsedSeconds(

                facts.pickedUpAt(),

                now
        );


        if (deliverySeconds >= DELIVERY_LIMIT) {

            return result(

                    DelayReason.DELIVERY_TAKING_LONGER,

                    true,

                    "Delivery has been in progress for "

                            + deliverySeconds

                            + " seconds and exceeded the operational threshold. The exact cause is not confirmed.",

                    now
            );
        }


        return result(

                DelayReason.OUT_FOR_DELIVERY,

                false,

                "The assigned rider has picked up the food.",

                now
        );
    }


    // =====================================================
    // RIDER CONNECTIVITY
    // =====================================================

    private DelayAssessment classifyRiderConnectivity(

            OrderSupportTools.OrderFacts facts,

            Instant now

    ) {

        if (facts.riderOnline() == null) {

            return result(

                    DelayReason.RIDER_LOCATION_UNAVAILABLE,

                    false,

                    "No current rider location is available. A delivery delay cannot be confirmed from location data alone.",

                    now
            );
        }


        if (!facts.riderOnline()) {

            return result(

                    DelayReason.RIDER_OFFLINE,

                    true,

                    "The assigned rider has no recent location heartbeat. This indicates a tracking connectivity issue, not necessarily a physical delivery delay.",

                    now
            );
        }


        return null;
    }


    // =====================================================
    // CALCULATE ELAPSED TIME
    // =====================================================

    private long elapsedSeconds(

            Instant start,

            Instant end

    ) {

        if (start == null || end == null) {

            return -1;
        }


        return Math.max(

                0,

                Duration.between(start, end).getSeconds()
        );
    }


    private DelayAssessment result(

            DelayReason reason,

            boolean delayDetected,

            String evidence,

            Instant observedAt

    ) {

        return new DelayAssessment(

                reason,

                delayDetected,

                evidence,

                observedAt
        );
    }


    // =====================================================
    // CLASSIFICATION RESPONSE
    // =====================================================

    public record DelayAssessment(

            DelayReason reason,

            boolean delayDetected,

            String evidence,

            Instant observedAt

    ) {
    }
}