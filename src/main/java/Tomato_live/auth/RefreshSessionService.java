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

    @org.springframework.beans.factory.annotation.Autowired
    private Tomato_live.email.EmailVerificationService
            worldEmailVerification;

    @org.springframework.beans.factory.annotation.Value(
            "${tomato.real-world.registration-enabled:false}"
    )
    private boolean worldEnrollmentEnabled;

    @org.springframework.beans.factory.annotation.Value(
            "${tomato.email.enabled:false}"
    )
    private boolean worldExternalEmailEnabled;

    private final org.springframework.security.oauth2.jwt.JwtDecoder jwtDecoder;


    public RefreshSessionService(

            JdbcTemplate jdbc,

            UserRepository userRepository,

            JwtService jwtService,

            org.springframework.security.oauth2.jwt.JwtDecoder jwtDecoder

    ) {

        this.jdbc = jdbc;

        this.userRepository = userRepository;

        this.jwtService = jwtService;
        this.jwtDecoder = jwtDecoder;
    }


    // ==========================================
    // CREATE PERSISTENT SESSION
    // ==========================================

    @Transactional
    public RefreshCredential create(
            UUID userId,
            String issuedAccessToken
    ) {

        org.springframework.security.oauth2.jwt.Jwt issued;

        try {

            issued = jwtDecoder.decode(issuedAccessToken);

        } catch (
                org.springframework.security.oauth2.jwt.JwtException exception
        ) {

            throw unauthorized();
        }

        if (!userId.toString().equals(issued.getSubject())) {
            throw unauthorized();
        }

        Object claim = issued.getClaims().get("av");

        if (!(claim instanceof Number version)) {
            throw unauthorized();
        }

        long expectedVersion = version.longValue();

        // Serialize refresh session creation against password resets.
        Long lockedVersion = jdbc.query("""
                SELECT auth_version
                FROM users
                WHERE id = ?
                  AND enabled = TRUE
                FOR UPDATE
                """,
                (rs, row) -> rs.getLong("auth_version"),
                userId
        ).stream().findFirst().orElseThrow(this::unauthorized);

        if (lockedVersion.longValue() != expectedVersion) {
            throw unauthorized();
        }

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

                    absolute_expires_at,

                    auth_version

                )

                VALUES (?, ?, ?, ?, ?)
                """,

                userId,

                hash(token),

                toTimestamp(expiresAt),

                toTimestamp(absoluteExpiry),
                expectedVersion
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

        return refresh(rawToken, null, null);
    }

    @Transactional
    public RefreshResult refresh(
            String rawToken,
            Tomato_live.user.AccountWorld requestedWorld,
            UUID expectedUserId
    ) {

        validateToken(rawToken);


        SessionRecord session = jdbc.query(

                """
                SELECT

                    id,

                    user_id,

                    expires_at,

                    absolute_expires_at,

                    auth_version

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

                        ).toInstant(),
                        rs.getLong("auth_version")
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


        if (!user.isEnabled()
                || user.getAuthVersion() != session.authVersion()) {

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


        Tomato_live.user.AccountWorld activeWorld =
                Tomato_live.user.AccountWorld.VIRTUAL;

        if (requestedWorld != null) {

            if (expectedUserId == null
                    || !expectedUserId.equals(user.getId())
                    || user.getRole() != Role.CUSTOMER) {
                throw unauthorized();
            }

            if (requestedWorld == Tomato_live.user.AccountWorld.REAL) {
                throw unauthorized();
            }

            int changed = jdbc.update(
                    """
                    UPDATE auth_refresh_sessions
                    SET active_world = ?
                    WHERE id = ?
                      AND revoked_at IS NULL
                    """,
                    requestedWorld.name(),
                    session.id()
            );

            if (changed != 1) {
                throw unauthorized();
            }

            activeWorld = requestedWorld;
        }

        String accessToken =
                jwtService.generateToken(user, activeWorld);


        AuthResponse response = new AuthResponse(

                user.getId(),

                user.getName(),

                user.getEmail(),

                user.getRole(),

                accessToken, activeWorld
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

    private void ensureRealWorldEnrollment(User user) {

        if (user.getAccountWorld()
                == Tomato_live.user.AccountWorld.REAL) {
            return;
        }

        Boolean enrolled = jdbc.queryForObject(
                """
                SELECT real_world_enrolled_at IS NOT NULL
                FROM users
                WHERE id = ?
                """,
                Boolean.class,
                user.getId()
        );

        if (Boolean.TRUE.equals(enrolled)) {
            return;
        }

        if (!worldEnrollmentEnabled
                || !worldExternalEmailEnabled
                || worldEmailVerification == null
                || !worldEmailVerification.isEnabled()) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Real World enrollment is unavailable"
            );
        }

        if (!Tomato_live.email.TransactionalEmailService
                .isSupportedRecipient(user.getEmail())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid personal email is required for Real World"
            );
        }

        int changed = jdbc.update(
                """
                UPDATE users
                SET real_world_enrolled_at = clock_timestamp(),
                    email_verified_at = NULL
                WHERE id = ?
                  AND role = 'CUSTOMER'
                  AND enabled = TRUE
                  AND account_world = 'VIRTUAL'
                  AND real_world_enrolled_at IS NULL
                """,
                user.getId()
        );

        if (changed == 0) {

            Boolean alreadyEnrolled = jdbc.queryForObject(
                    """
                    SELECT real_world_enrolled_at IS NOT NULL
                    FROM users
                    WHERE id = ?
                      AND enabled = TRUE
                    """,
                    Boolean.class,
                    user.getId()
            );

            if (!Boolean.TRUE.equals(alreadyEnrolled)) {
                throw unauthorized();
            }

            return;
        }

        jdbc.update(
                """
                UPDATE password_reset_challenges
                SET invalidated_at = clock_timestamp()
                WHERE user_id = ?
                  AND consumed_at IS NULL
                  AND invalidated_at IS NULL
                """,
                user.getId()
        );

        var result =
                worldEmailVerification.requestCode(user.getId());

        if (result != Tomato_live.email.EmailVerificationService.Result.QUEUED) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to start Real World verification"
            );
        }
    }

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

            Instant absoluteExpiresAt,

            long authVersion

    ) {
    }
}
