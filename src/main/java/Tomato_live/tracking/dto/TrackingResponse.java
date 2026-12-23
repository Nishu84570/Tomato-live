package Tomato_live.tracking.dto;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record TrackingResponse(

        @JsonProperty("order_id")
        UUID orderId,

        OrderStatus status,

        @JsonProperty("payment_status")
        PaymentStatus paymentStatus,

        @JsonProperty("rider_id")
        UUID riderId,

        @JsonProperty("rider_location")
        Location riderLocation,

        LocationPoint pickup,

        LocationPoint delivery,

        @JsonProperty("eta_minutes")
        Integer etaMinutes,

        @JsonProperty("eta_seconds")
        Long etaSeconds,

        @JsonProperty("distance_remaining_km")
        Double distanceRemainingKm,

        @JsonProperty("estimated_delivery_at")
        Instant estimatedDeliveryAt,

        @JsonProperty("eta_source")
        String etaSource,

        @JsonProperty("preparation_due_at")
        Instant preparationDueAt,

        @JsonProperty("updated_at")
        Instant updatedAt,

        @JsonProperty("event_time")
        Instant eventTime

) {

    public record Location(

            double lat,

            double lng,

            boolean online,

            @JsonProperty("last_seen")
            long lastSeen

    ) {
    }


    public record LocationPoint(

            double lat,

            double lng

    ) {
    }
}