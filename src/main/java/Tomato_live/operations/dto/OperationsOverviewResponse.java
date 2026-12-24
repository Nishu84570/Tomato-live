package Tomato_live.operations.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record OperationsOverviewResponse(

        long totalOrders,

        long placedOrders,

        long acceptedOrders,

        long readyOrders,

        long pickedUpOrders,

        long deliveredOrders,

        long cancelledOrders,

        long activeOrders,

        long paidOrders,

        long refundedOrders,

        long ordersToday,

        BigDecimal deliveredOrderValue,

        BigDecimal paidOrderValue,

        BigDecimal refundedOrderValue,

        long totalCustomers,

        long totalRestaurants,

        long totalRiders,

        double deliverySuccessRate,

        Instant observedAt

) {
}