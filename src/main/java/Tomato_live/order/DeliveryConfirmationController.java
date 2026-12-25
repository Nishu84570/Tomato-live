package Tomato_live.order;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders/{orderId}/delivery-confirmation")
public class DeliveryConfirmationController {

    private final DeliveryConfirmationService confirmationService;

    public DeliveryConfirmationController(
            DeliveryConfirmationService confirmationService
    ) {
        this.confirmationService = confirmationService;
    }

    @GetMapping
    public DeliveryConfirmationService.ConfirmationResponse
    getConfirmation(
            @PathVariable UUID orderId,
            @AuthenticationPrincipal Jwt jwt
    ) {

        return confirmationService.getConfirmation(
                orderId,
                jwt
        );
    }

    @PostMapping("/verify")
    public DeliveryConfirmationService.ConfirmationResponse
    verifyConfirmation(
            @PathVariable UUID orderId,
            @RequestBody VerifyOtpRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {

        return confirmationService.verify(
                orderId,
                request.otp(),
                jwt
        );
    }

    public record VerifyOtpRequest(String otp) {
    }
}