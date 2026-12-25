package Tomato_live.support.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;


public record SupportAskRequest(

        @NotBlank(message = "Question is required")

        @Size(
                max = 2000,
                message = "Question is too long"
        )

        @JsonAlias({"message", "query"})
        String question,

        @JsonAlias("order_id")
        UUID orderId

) {
}