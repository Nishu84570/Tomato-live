package Tomato_live.order.dto;

import Tomato_live.order.OrderStatus;

import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(

        @NotNull(message = "Order status is required")
        @JsonAlias({
                "new_status",
                "newStatus"
        })
        OrderStatus status

) {
}