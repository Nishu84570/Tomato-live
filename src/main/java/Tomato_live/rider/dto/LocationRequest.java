package Tomato_live.rider.dto;

import jakarta.validation.constraints.*;

public record LocationRequest(

        @NotNull(message = "Latitude is required")
        @DecimalMin("-85.05112878")
        @DecimalMax("85.05112878")
        Double lat,

        @NotNull(message = "Longitude is required")
        @DecimalMin("-180")
        @DecimalMax("180")
        Double lng

) {
}