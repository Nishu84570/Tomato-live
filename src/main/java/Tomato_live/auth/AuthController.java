package Tomato_live.auth;

import Tomato_live.auth.dto.AuthResponse;
import Tomato_live.auth.dto.LoginRequest;
import Tomato_live.auth.dto.RegisterRequest;

import jakarta.servlet.http.HttpServletRequest;

import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.time.Duration;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String COOKIE_NAME =

            "tomato_refresh_session";


    private final AuthService authService;

    private final RefreshSessionService refreshService;


    @Value("${tomato.auth.cookie-secure:false}")
    private boolean secureCookie;


    public AuthController(

            AuthService authService,

            RefreshSessionService refreshService

    ) {

        this.authService = authService;

        this.refreshService = refreshService;
    }


    // ==========================================
    // REGISTER
    // ==========================================

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(

            @Valid
            @RequestBody RegisterRequest request,

            @CookieValue(

                    name = COOKIE_NAME,

                    required = false

            )
            String oldRefreshToken,

            HttpServletRequest servletRequest

    ) {

        AuthResponse response =

                authService.register(request);


        refreshService.revoke(oldRefreshToken);


        var credential =

                refreshService.create(response.id(), response.token());


        return ResponseEntity

                .status(HttpStatus.CREATED)

                .cacheControl(CacheControl.noStore())

                .header(

                        HttpHeaders.SET_COOKIE,

                        buildCookie(

                                credential.token(),

                                credential.maxAgeSeconds(),

                                servletRequest
                        ).toString()
                )

                .body(response);
    }


    // ==========================================
    // LOGIN
    // ==========================================

    @PostMapping(

            value = "/login",

            params = "!mode"
    )
    public ResponseEntity<AuthResponse> login(

            @Valid
            @RequestBody LoginRequest request,

            @CookieValue(

                    name = COOKIE_NAME,

                    required = false

            )
            String oldRefreshToken,

            HttpServletRequest servletRequest

    ) {

        AuthResponse response =

                authService.login(request);


        refreshService.revoke(oldRefreshToken);


        var credential =

                refreshService.create(response.id(), response.token());


        return ResponseEntity.ok()

                .cacheControl(CacheControl.noStore())

                .header(

                        HttpHeaders.SET_COOKIE,

                        buildCookie(

                                credential.token(),

                                credential.maxAgeSeconds(),

                                servletRequest
                        ).toString()
                )

                .body(response);
    }


    // ==========================================
    // REFRESH ACCESS TOKEN
    // ==========================================

    @PostMapping(

            value = "/login",

            params = "mode=refresh",

            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<AuthResponse> refresh(

            @RequestBody Map<String, Object> ignored,

            @CookieValue(

                    name = COOKIE_NAME,

                    required = false

            )
            String refreshToken,

            HttpServletRequest servletRequest

    ) {

        var result =

                refreshSessionForWorld(refreshToken, ignored);


        return ResponseEntity.ok()

                .cacheControl(CacheControl.noStore())

                .header(

                        HttpHeaders.SET_COOKIE,

                        buildCookie(

                                result.credential().token(),

                                result.credential().maxAgeSeconds(),

                                servletRequest
                        ).toString()
                )

                .body(result.response());
    }


    // ==========================================
    // MANUAL LOGOUT
    // ==========================================

    @PostMapping(

            value = "/login",

            params = "mode=logout",

            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<Map<String, Boolean>> logout(

            @RequestBody Map<String, Object> ignored,

            @CookieValue(

                    name = COOKIE_NAME,

                    required = false

            )
            String refreshToken,

            HttpServletRequest servletRequest

    ) {

        refreshService.revoke(refreshToken);


        return ResponseEntity.ok()

                .cacheControl(CacheControl.noStore())

                .header(

                        HttpHeaders.SET_COOKIE,

                        buildCookie(

                                "",

                                0,

                                servletRequest
                        ).toString()
                )

                .body(

                        Map.of(

                                "logged_out",

                                true
                        )
                );
    }


    // ==========================================
    // CURRENT USER
    // ==========================================

    @GetMapping("/me")
    public ResponseEntity<Map<String, String>> me(

            @AuthenticationPrincipal Jwt jwt

    ) {

        return ResponseEntity.ok()

                .cacheControl(CacheControl.noStore())

                .body(

                        Map.of(

                                "id",

                                jwt.getSubject(),

                                "role",

                                jwt.getClaimAsString("role"),

                                "world",

                                Tomato_live.security.AccountWorldFilter
                                        .resolve(jwt).name()
                        )
                );
    }


    // ==========================================
    // HTTP-ONLY REFRESH COOKIE
    // ==========================================

    private RefreshSessionService.RefreshResult refreshSessionForWorld(
            String refreshToken,
            Map<String, Object> request
    ) {

        Object requested = request.get("world");

        if (requested == null) {
            return refreshService.refresh(refreshToken);
        }

        Tomato_live.user.AccountWorld world;
        java.util.UUID accountId;

        try {

            if (!(requested instanceof String value)) {
                throw new IllegalArgumentException();
            }

            world = Tomato_live.user.AccountWorld.valueOf(value);

            accountId = java.util.UUID.fromString(
                    String.valueOf(request.get("accountId"))
            );

        } catch (IllegalArgumentException exception) {

            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid world switch request"
            );
        }

        return refreshService.refresh(
                refreshToken,
                world,
                accountId
        );
    }

    private ResponseCookie buildCookie(

            String value,

            long maxAgeSeconds,

            HttpServletRequest request

    ) {

        return ResponseCookie

                .from(

                        COOKIE_NAME,

                        value
                )

                .httpOnly(true)

                .secure(

                        secureCookie

                        ||

                        request.isSecure()
                )

                .sameSite("Strict")

                .path("/api/auth")

                .maxAge(

                        Duration.ofSeconds(

                                maxAgeSeconds
                        )
                )

                .build();
    }
}
