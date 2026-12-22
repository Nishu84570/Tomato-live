package Tomato_live.order.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CreateOrderRequest(

        @JsonProperty("restaurant_id")
        @JsonAlias("restaurantId")
        UUID restaurantId,

        @JsonAlias("amount")
        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        BigDecimal total,

        @Size(max = 800)
        String description,

        @JsonProperty("delivery_lat")
        @JsonAlias("deliveryLat")
        @DecimalMin("-90")
        @DecimalMax("90")
        Double deliveryLat,

        @JsonProperty("delivery_lng")
        @JsonAlias("deliveryLng")
        @DecimalMin("-180")
        @DecimalMax("180")
        Double deliveryLng,

        @JsonAlias({
                "delivery_location",
                "deliveryLocation",
                "dropoff"
        })
        @Valid
        DeliveryLocation delivery,

        @Valid
        @Size(max = 100)
        List<ItemRequest> items

) {

    public record DeliveryLocation(

            @NotNull
            @DecimalMin("-90")
            @DecimalMax("90")
            Double lat,

            @NotNull
            @DecimalMin("-180")
            @DecimalMax("180")
            Double lng

    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ItemRequest(

            @JsonProperty("menu_item_id")
            @JsonAlias({
                    "menuItemId",
                    "item_id",
                    "itemId",
                    "id"
            })
            UUID menuItemId,

            @JsonAlias("qty")
            @Min(1)
            @Max(100)
            Integer quantity

    ) {
    }
}