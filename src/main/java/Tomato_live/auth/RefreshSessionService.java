package Tomato_live.auth;

import Tomato_live.auth.dto.AuthResponse;

import Tomato_live.security.JwtService;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RefreshSessionService {

    private static final SecureRandom RANDOM =
            new SecureRandom();


    private static final Duration CUSTOMER_IDLE_LIMIT =

            Duration.ofDays(30);


    private static final Duration CUSTOMER_ABSOLUTE_LIMIT =

            Duration.ofDays(180);


    private static final Duration ADMIN_IDLE_LIMIT =

            Duration.ofDays(1);


    private static final Duration ADMIN_ABSOLUTE_LIMIT =

            Duration.ofDays(7);


    private final JdbcTemplate jdbc;

    private final UserRepository userRepository;

    private final JwtService jwtService;


    public RefreshSessionService(

            JdbcTemplate jdbc,

            UserRepository userRepository,

            JwtService jwtService

    ) {

        this.jdbc = jdbc;

        this.userRepository = userRepository;

        this.jwtService = jwtService;
    }


    // ==========================================
    // CREATE PERSISTENT SESSION
    // ==========================================

    @Transactional
    public RefreshCredential create(

            UUID userId

    ) {

        User user = userRepository.findById(userId)

                .orElseThrow(this::unauthorized);


        if (!user.isEnabled()) {

            throw unauthorized();
        }


        String token =
                generateToken();


        Instant now =
                Instant.now();


        Instant absoluteExpiry =

                now.plus(

                        absoluteDuration(user.getRole())
                );


        Instant expiresAt =

                minimum(

                        now.plus(
                                idleDuration(user.getRole())
                        ),

                        absoluteExpiry
                );


        jdbc.update(

                """
                INSERT INTO auth_refresh_sessions (

                    user_id,

                    token_hash,

                    expires_at,

                    absolute_expires_at

                )

                VALUES (?, ?, ?, ?)
                """,

                userId,

                hash(token),

                toTimestamp(expiresAt),

                toTimestamp(absoluteExpiry)
        );


        return new RefreshCredential(

                token,

                remainingSeconds(expiresAt)
        );
    }


    // ==========================================
    // AUTOMATIC ACCESS TOKEN REFRESH
    // ==========================================

    @Transactional
    public RefreshResult refresh(String rawToken) {

        validateToken(rawToken);


        SessionRecord session = jdbc.query(

                """
                SELECT

                    id,

                    user_id,

                    expires_at,

                    absolute_expires_at

                FROM auth_refresh_sessions

                WHERE token_hash = ?

                  AND revoked_at IS NULL

                FOR UPDATE
                """,

                (rs, rowNum) -> new SessionRecord(

                        rs.getObject("id", UUID.class),

                        rs.getObject("user_id", UUID.class),

                        rs.getObject(

                                "expires_at",

                                OffsetDateTime.class

                        ).toInstant(),

                        rs.getObject(

                                "absolute_expires_at",

                                OffsetDateTime.class

                        ).toInstant()
                ),

                hash(rawToken)

        ).stream().findFirst()

                .orElseThrow(this::unauthorized);


        Instant now =
                Instant.now();


        if (

                !session.expiresAt().isAfter(now)

                ||

                !session.absoluteExpiresAt().isAfter(now)

        ) {

            throw unauthorized();
        }


        User user =

                userRepository.findById(
                        session.userId()
                )

                .orElseThrow(this::unauthorized);


        if (!user.isEnabled()) {

            throw unauthorized();
        }


        Instant newExpiry =

                minimum(

                        now.plus(
                                idleDuration(user.getRole())
                        ),

                        session.absoluteExpiresAt()
                );


        jdbc.update(

                """
                UPDATE auth_refresh_sessions

                SET

                    expires_at = ?,

                    last_used_at = clock_timestamp()

                WHERE id = ?

                  AND revoked_at IS NULL
                """,

                toTimestamp(newExpiry),

                session.id()
        );


        String accessToken =

                jwtService.generateToken(user);


        AuthResponse response = new AuthResponse(

                user.getId(),

                user.getName(),

                user.getEmail(),

                user.getRole(),

                accessToken
        );


        return new RefreshResult(

                response,

                new RefreshCredential(

                        rawToken,

                        remainingSeconds(newExpiry)
                )
        );
    }


    // ==========================================
    // REVOKE SESSION ON LOGOUT
    // ==========================================

    @Transactional
    public void revoke(String rawToken) {

        if (

                rawToken == null

                ||

                !rawToken.matches("[A-Za-z0-9_-]{43}")

        ) {

            return;
        }


        jdbc.update(

                """
                UPDATE auth_refresh_sessions

                SET revoked_at = clock_timestamp()

                WHERE token_hash = ?

                  AND revoked_at IS NULL
                """,

                hash(rawToken)
        );
    }


    // ==========================================
    // SESSION DURATIONS
    // ==========================================

    private Duration idleDuration(Role role) {

        return role == Role.ADMIN

                ? ADMIN_IDLE_LIMIT

                : CUSTOMER_IDLE_LIMIT;
    }


    private Duration absoluteDuration(Role role) {

        return role == Role.ADMIN

                ? ADMIN_ABSOLUTE_LIMIT

                : CUSTOMER_ABSOLUTE_LIMIT;
    }


    // ==========================================
    // SECURE TOKEN GENERATION
    // ==========================================

    private String generateToken() {

        byte[] bytes = new byte[32];


        RANDOM.nextBytes(bytes);


        return Base64.getUrlEncoder()

                .withoutPadding()

                .encodeToString(bytes);
    }


    // ==========================================
    // HASH REFRESH TOKEN
    // ==========================================

    private String hash(String token) {

        try {

            MessageDigest digest =

                    MessageDigest.getInstance(
                            "SHA-256"
                    );


            byte[] hashed = digest.digest(

                    token.getBytes(
                            StandardCharsets.UTF_8
                    )
            );


            return HexFormat.of()

                    .formatHex(hashed);


        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(

                    "SHA-256 unavailable",

                    exception
            );
        }
    }


    private void validateToken(String token) {

        if (

                token == null

                ||

                !token.matches("[A-Za-z0-9_-]{43}")

        ) {

            throw unauthorized();
        }
    }


    private ResponseStatusException unauthorized() {

        return new ResponseStatusException(

                HttpStatus.UNAUTHORIZED,

                "Persistent session is invalid or expired"
        );
    }


    private Instant minimum(

            Instant first,

            Instant second

    ) {

        return first.isBefore(second)

                ? first

                : second;
    }


    private OffsetDateTime toTimestamp(Instant value) {

        return value.atOffset(

                java.time.ZoneOffset.UTC
        );
    }


    private long remainingSeconds(Instant expiresAt) {

        return Math.max(

                0,

                Duration.between(

                        Instant.now(),

                        expiresAt

                ).toSeconds()
        );
    }


    // ==========================================
    // RECORDS
    // ==========================================

    public record RefreshCredential(

            String token,

            long maxAgeSeconds

    ) {
    }


    public record RefreshResult(

            AuthResponse response,

            RefreshCredential credential

    ) {
    }


    private record SessionRecord(

            UUID id,

            UUID userId,

            Instant expiresAt,

            Instant absoluteExpiresAt

    ) {
    }
}