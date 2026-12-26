package Tomato_live.order.dto;

import Tomato_live.order.Order;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(

        UUID id,

        @JsonProperty("customer_id")
        UUID customerId,

        @JsonProperty("restaurant_id")
        UUID restaurantId,

        @JsonProperty("rider_id")
        UUID riderId,

        OrderStatus status,

        @JsonProperty("payment_status")
        PaymentStatus paymentStatus,

        BigDecimal total,

        String description,

        @JsonProperty("pickup_lat")
        double pickupLat,

        @JsonProperty("pickup_lng")
        double pickupLng,

        @JsonProperty("delivery_lat")
        double deliveryLat,

        @JsonProperty("delivery_lng")
        double deliveryLng,

        @JsonProperty("created_at")
        Instant createdAt,

        @JsonProperty("updated_at")
        Instant updatedAt,

        @JsonProperty("paid_at")
        Instant paidAt,

        @JsonProperty("accepted_at")
        Instant acceptedAt,

        @JsonProperty("preparation_due_at")
        Instant preparationDueAt,

        @JsonProperty("ready_at")
        Instant readyAt,

        @JsonProperty("assigned_at")
        Instant assignedAt,

        @JsonProperty("picked_up_at")
        Instant pickedUpAt,

        @JsonProperty("delivered_at")
        Instant deliveredAt,

        @JsonProperty("cancelled_at")
        Instant cancelledAt,

        @JsonProperty("cancellation_reason")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String cancellationReason

) {

    public static OrderResponse from(Order order) {

        return new OrderResponse(

                order.getId(),

                order.getCustomerId(),

                order.getRestaurantId(),

                order.getRiderId(),

                order.getStatus(),

                order.getPaymentStatus(),

                order.getTotal(),

                order.getDescription(),

                order.getPickupLat(),

                order.getPickupLng(),

                order.getDeliveryLat(),

                order.getDeliveryLng(),

                order.getCreatedAt(),

                order.getUpdatedAt(),

                order.getPaidAt(),

                order.getAcceptedAt(),

                order.getPreparationDueAt(),

                order.getReadyAt(),

                order.getAssignedAt(),

                order.getPickedUpAt(),

                order.getDeliveredAt(),

                order.getCancelledAt(),

                order.getCancellationReason()
        );
    }
}