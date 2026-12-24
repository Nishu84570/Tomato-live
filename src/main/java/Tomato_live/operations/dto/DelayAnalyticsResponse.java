package Tomato_live.operations.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DelayAnalyticsResponse(

        long monitoredOrders,

        long delayedOrders,

        double delayPercentage,

        List<ReasonSummary> reasons,

        List<DelayedOrder> recentDelayedOrders,

        String classificationSource,

        Instant observedAt

) {

    public record ReasonSummary(

            String reason,

            long orderCount

    ) {
    }


    public record DelayedOrder(

            UUID orderId,

            String status,

            String delayReason,

            long delaySeconds,

            Instant referenceTime

    ) {
    }
}