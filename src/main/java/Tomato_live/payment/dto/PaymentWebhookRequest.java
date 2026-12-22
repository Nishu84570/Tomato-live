package Tomato_live.payment.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentWebhookRequest(

        @NotBlank(message = "Event ID is required")
        @Size(max = 180)
        String id,

        @NotBlank(message = "Event type is required")
        @Pattern(
                regexp = "payment\\.succeeded",
                message = "Unsupported payment event type"
        )
        String type,

        @NotNull(message = "Payment data is required")
        @Valid
        PaymentData data

) {

    public record PaymentData(

            @JsonProperty("order_id")
            @NotNull(message = "Order ID is required")
            UUID orderId,

            @NotNull(message = "Amount is required")
            @DecimalMin("0.01")
            @Digits(integer = 10, fraction = 2)
            BigDecimal amount

    ) {
    }
}