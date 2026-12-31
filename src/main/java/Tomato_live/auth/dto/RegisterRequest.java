package Tomato_live.auth.dto;

import Tomato_live.user.AccountWorld;
import jakarta.validation.constraints.*;

public record RegisterRequest(

        @NotBlank(message = "Name is required")
        @Size(max = 100)
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email address")
        @Size(max = 254)
        String email,

        @NotBlank(message = "Password is required")
        @Size(
                min = 8,
                max = 72,
                message = "Password must contain 8 to 72 characters"
        )
        String password,

        AccountWorld world

) {

    public RegisterRequest {
        if (world == null) {
            world = AccountWorld.VIRTUAL;
        }
    }

    public RegisterRequest(
            String name,
            String email,
            String password
    ) {
        this(
                name,
                email,
                password,
                AccountWorld.VIRTUAL
        );
    }
}
