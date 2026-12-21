package Tomato_live.auth.dto;

import Tomato_live.user.Role;

import java.util.UUID;

public record AuthResponse(

        UUID id,

        String name,

        String email,

        Role role,

        String token

) {
}