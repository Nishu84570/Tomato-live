package Tomato_live.security;

import Tomato_live.user.User;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;

    private static final long EXPIRATION_SECONDS = 3600;

    public JwtService(JwtEncoder jwtEncoder) {
        this.jwtEncoder = jwtEncoder;
    }

    public String generateToken(User user) {

        return generateToken(user, Tomato_live.user.AccountWorld.VIRTUAL);
    }

    public String generateToken(
            User user,
            Tomato_live.user.AccountWorld activeWorld
    ) {

        if (activeWorld == null) {
            throw new IllegalArgumentException(
                    "Active world is required"
            );
        }

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()

                .issuer("tomato-ai")
                .subject(user.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(EXPIRATION_SECONDS))
                .claim("role", user.getRole().name())
                .claim("world", Tomato_live.user.AccountWorld.VIRTUAL.name())
                .claim("av", user.getAuthVersion())

                .build();

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .build();

        return jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();
    }
}
