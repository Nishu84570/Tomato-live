package Tomato_live.auth;

import Tomato_live.email.PasswordResetService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {

    private final PasswordResetService service;
    private final boolean enabled;

    public PasswordResetController(
            PasswordResetService service,
            @Value("${tomato.email.password-reset-enabled:false}")
            boolean enabled
    ) {
        this.service = service;
        this.enabled = enabled;
    }

    @GetMapping("/status")
    public ResponseEntity<?> status() {

        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(Map.of("enabled", enabled));
    }

    @PostMapping("/request")
    public ResponseEntity<?> request(
            @Valid @RequestBody ResetRequest request
    ) {

        service.requestCode(request.email());

        return ResponseEntity.accepted()
            .cacheControl(CacheControl.noStore())
            .body(Map.of(
                "status", "ACCEPTED",
                "message",
                "If an eligible account exists, a reset code will be sent."
            ));
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verify(
            @Valid @RequestBody VerifyRequest request
    ) {

        var result = service.verifyOtp(
            request.email(),
            request.code()
        );

        if ("VERIFIED".equals(result.status())) {

            return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                    "status", "VERIFIED",
                    "resetToken", result.resetToken()
                ));
        }

        return ResponseEntity.status(
                "DISABLED".equals(result.status()) ? 503 : 400
            )
            .cacheControl(CacheControl.noStore())
            .body(Map.of("status", result.status()));
    }

    @PostMapping("/confirm")
    public ResponseEntity<?> confirm(
            @Valid @RequestBody ResetConfirmation request
    ) {

        var result = service.confirmReset(
            request.email(),
            request.resetToken(),
            request.newPassword()
        );

        int status = switch (result) {
            case RESET -> 200;
            case DISABLED -> 503;
            default -> 400;
        };

        return ResponseEntity.status(status)
            .cacheControl(CacheControl.noStore())
            .body(Map.of("status", result.name()));
    }

    public record ResetRequest(
        @NotBlank @Email @Size(max = 254)
        String email
    ) {}

    public record VerifyRequest(
        @NotBlank @Email @Size(max = 254)
        String email,

        @NotBlank @Pattern(regexp = "[0-9]{6}")
        String code
    ) {}

    public record ResetConfirmation(
        @NotBlank @Email @Size(max = 254)
        String email,

        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}")
        String resetToken,

        @NotBlank @Size(min = 8, max = 72)
        String newPassword
    ) {}
}