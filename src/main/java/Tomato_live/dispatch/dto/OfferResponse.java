package Tomato_live.dispatch.dto;

import Tomato_live.dispatch.OfferStatus;
import Tomato_live.dispatch.RiderOffer;
import Tomato_live.order.Order;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record OfferResponse(

        @JsonProperty("offer_id")
        UUID offerId,

        @JsonProperty("order_id")
        UUID orderId

) {

    public static OfferResponse from(RiderOffer offer) {

        return new OfferResponse(

                offer.getId(),

                offer.getOrderId()
        );
    }


    // Additional details for rider frontend.

    public record Details(

            @JsonProperty("offer_id")
            UUID offerId,

            @JsonProperty("order_id")
            UUID orderId,

            OfferStatus status,

            @JsonProperty("expires_at")
            Instant expiresAt,

            @JsonProperty("pickup_lat")
            double pickupLat,

            @JsonProperty("pickup_lng")
            double pickupLng,

            @JsonProperty("delivery_lat")
            double deliveryLat,

            @JsonProperty("delivery_lng")
            double deliveryLng,

            String description

    ) {

        public static Details from(

                RiderOffer offer,

                Order order

        ) {

            return new Details(

                    offer.getId(),

                    offer.getOrderId(),

                    offer.getStatus(),

                    offer.getExpiresAt(),

                    order.getPickupLat(),

                    order.getPickupLng(),

                    order.getDeliveryLat(),

                    order.getDeliveryLng(),

                    order.getDescription()
            );
        }
    }
}