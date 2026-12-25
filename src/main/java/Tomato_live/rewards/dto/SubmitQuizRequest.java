package Tomato_live.rewards.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record SubmitQuizRequest(

        @NotNull(message = "Answers are required")

        @Size(
                max = 25,
                message = "A maximum of 25 answers is allowed"
        )

        Map<
                @NotNull UUID,

                @NotNull
                @Min(0)
                @Max(3)
                Integer
                > answers

) {
}