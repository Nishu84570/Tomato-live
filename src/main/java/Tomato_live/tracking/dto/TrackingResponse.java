package Tomato_live.tracking.dto;

import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;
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
        Instant eventTime,

        @JsonProperty("restaurant_id")
        UUID restaurantId,

        @JsonProperty("restaurant_name")
        String restaurantName,

        @JsonProperty("rider_name")
        String riderName,

        @JsonProperty("arrived_at")
        Instant arrivedAt,

        @JsonProperty("verified_at")
        Instant verifiedAt,

        @JsonProperty("multi_restaurant")
        boolean multiRestaurant,

        @JsonProperty("pickup_stops")
        List<PickupStop> pickupStops,

        @JsonProperty("current_restaurant_name")
        String currentRestaurantName,

        @JsonProperty("current_stop_number")
        Integer currentStopNumber,

        @JsonProperty("total_pickups")
        int totalPickups,

        @JsonProperty("completed_pickups")
        int completedPickups,

        @JsonProperty("delivery_phase")
        String deliveryPhase,

        @JsonProperty("pickup_waiting")
        boolean pickupWaiting,

        @JsonProperty("pickup_wait_until")
        Instant pickupWaitUntil

) {

    // Original evaluation API constructor.

    public TrackingResponse(
            UUID orderId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            UUID riderId,
            Location riderLocation,
            LocationPoint pickup,
            LocationPoint delivery,
            Integer etaMinutes,
            Long etaSeconds,
            Double distanceRemainingKm,
            Instant estimatedDeliveryAt,
            String etaSource,
            Instant preparationDueAt,
            Instant updatedAt,
            Instant eventTime
    ) {

        this(
                orderId,
                status,
                paymentStatus,
                riderId,
                riderLocation,
                pickup,
                delivery,
                etaMinutes,
                etaSeconds,
                distanceRemainingKm,
                estimatedDeliveryAt,
                etaSource,
                preparationDueAt,
                updatedAt,
                eventTime,
                null,
                null,
                null,
                null,
                null,
                false,
                List.of(),
                null,
                null,
                0,
                0,
                null,
                false,
                null
        );
    }

    // Existing multi-restaurant constructor compatibility.

    public TrackingResponse(
            UUID orderId,
            OrderStatus status,
            PaymentStatus paymentStatus,
            UUID riderId,
            Location riderLocation,
            LocationPoint pickup,
            LocationPoint delivery,
            Integer etaMinutes,
            Long etaSeconds,
            Double distanceRemainingKm,
            Instant estimatedDeliveryAt,
            String etaSource,
            Instant preparationDueAt,
            Instant updatedAt,
            Instant eventTime,
            UUID restaurantId,
            String restaurantName,
            String riderName,
            Instant arrivedAt,
            Instant verifiedAt,
            boolean multiRestaurant,
            List<PickupStop> pickupStops,
            String currentRestaurantName,
            Integer currentStopNumber,
            int totalPickups,
            int completedPickups,
            String deliveryPhase
    ) {

        this(
                orderId,
                status,
                paymentStatus,
                riderId,
                riderLocation,
                pickup,
                delivery,
                etaMinutes,
                etaSeconds,
                distanceRemainingKm,
                estimatedDeliveryAt,
                etaSource,
                preparationDueAt,
                updatedAt,
                eventTime,
                restaurantId,
                restaurantName,
                riderName,
                arrivedAt,
                verifiedAt,
                multiRestaurant,
                pickupStops,
                currentRestaurantName,
                currentStopNumber,
                totalPickups,
                completedPickups,
                deliveryPhase,
                false,
                null
        );
    }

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

    // ==========================================
    // RESTAURANT PICKUP DETAILS
    // ==========================================

    public record PickupStop(

            @JsonProperty("stop_no")
            int stopNo,

            @JsonProperty("restaurant_id")
            UUID restaurantId,

            @JsonProperty("restaurant_name")
            String restaurantName,

            double lat,

            double lng,

            String status,

            @JsonProperty("ready_at")
            Instant readyAt,

            @JsonProperty("collected_at")
            Instant collectedAt,

            @JsonProperty("distance_from_previous_km")
            Double distanceFromPreviousKm,

            @JsonProperty("arrived_at")
            Instant arrivedAt,

            @JsonProperty("pickup_due_at")
            Instant pickupDueAt,

            List<PickupItem> items

    ) {

        public PickupStop(
                int stopNo,
                UUID restaurantId,
                String restaurantName,
                double lat,
                double lng,
                String status,
                Instant readyAt,
                Instant collectedAt
        ) {

            this(
                    stopNo,
                    restaurantId,
                    restaurantName,
                    lat,
                    lng,
                    status,
                    readyAt,
                    collectedAt,
                    null,
                    null,
                    null,
                    List.of()
            );
        }
    }

    // ==========================================
    // FOOD COLLECTED FROM RESTAURANT
    // ==========================================

    public record PickupItem(

            @JsonProperty("menu_item_id")
            UUID menuItemId,

            String name,

            int quantity

    ) {
    }
}