package Tomato_live.auth.dto;

import Tomato_live.user.Role;
import Tomato_live.user.AccountWorld;

import java.util.UUID;

public record AuthResponse(

        UUID id,

        String name,

        String email,

        Role role,

        String token,

        AccountWorld world

) {

    public AuthResponse(
            UUID id,
            String name,
            String email,
            Role role,
            String token
    ) {
        this(
                id,
                name,
                email,
                role,
                token,
                AccountWorld.VIRTUAL
        );
    }
}
