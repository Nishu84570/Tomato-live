package Tomato_live.email;

import Tomato_live.order.OrderAuthorizationService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/email")
public class EmailVerificationController {

    private final EmailVerificationService verification;
    private final OrderAuthorizationService authorization;

    public EmailVerificationController(
            EmailVerificationService verification,
            OrderAuthorizationService authorization
    ) {

        this.verification = verification;
        this.authorization = authorization;
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Boolean>> status(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID userId = authorization.requireCustomer(jwt);

        boolean required = verification.isEnabled();

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "required", required,
                        "verified",
                        required && verification.isVerified(userId)
                ));
    }

    @PostMapping("/request")
    public ResponseEntity<Map<String, String>> requestCode(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID userId = authorization.requireCustomer(jwt);

        return response(verification.requestCode(userId));
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, String>> verify(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VerificationRequest request
    ) {

        UUID userId = authorization.requireCustomer(jwt);

        return response(
                verification.verify(userId, request.code())
        );
    }

    private ResponseEntity<Map<String, String>> response(
            EmailVerificationService.Result result
    ) {

        HttpStatus status = switch (result) {

            case QUEUED -> HttpStatus.ACCEPTED;

            case VERIFIED, ALREADY_VERIFIED -> HttpStatus.OK;

            case COOLDOWN, DAILY_LIMIT, LOCKED, QUOTA_EXHAUSTED ->
                    HttpStatus.TOO_MANY_REQUESTS;

            case INVALID_CODE -> HttpStatus.BAD_REQUEST;

            case EXPIRED -> HttpStatus.GONE;

            case UNAVAILABLE -> HttpStatus.FORBIDDEN;

            case DISABLED -> HttpStatus.CONFLICT;
        };

        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", result.name()));
    }

    public record VerificationRequest(

            @NotBlank
            @Pattern(regexp = "[0-9]{6}")
            String code

    ) {
    }
}