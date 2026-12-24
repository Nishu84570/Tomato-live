package Tomato_live.operations.dto;

import java.time.Instant;

public record DispatchMetricsResponse(

        long waitingOrders,

        long assignedReadyOrders,

        long ordersOutForDelivery,

        long delayedAssignments,

        long oldestWaitingSeconds,

        double averageWaitingSeconds,

        long registeredRiders,

        long ridersWithActiveOrders,

        long activeRiderAssignments,

        Long onlineRiders,

        Long availableDeliverySlots,

        Double riderUtilizationPercentage,

        String dispatchPressure,

        String capacityDataSource,

        Instant observedAt

) {
}