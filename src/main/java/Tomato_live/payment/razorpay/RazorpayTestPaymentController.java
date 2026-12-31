package Tomato_live.payment.razorpay;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/real/payments/razorpay/orders")
@ConditionalOnProperty(
        prefix = "tomato.razorpay",
        name = "test-enabled",
        havingValue = "true"
)
public class RazorpayTestPaymentController {

    private final RazorpayTestPaymentService service;

    public RazorpayTestPaymentController(
            RazorpayTestPaymentService service
    ) {
        this.service = service;
    }

    @PostMapping("/{orderId}/checkout")
    public RazorpayTestPaymentService.CheckoutResponse checkout(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID orderId
    ) {
        return service.checkout(jwt, orderId);
    }

    @PostMapping("/{orderId}/verify")
    public RazorpayTestPaymentService.VerificationResponse verify(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID orderId,
            @RequestBody RazorpayTestPaymentService.VerifyRequest request
    ) {
        return service.verify(jwt, orderId, request);
    }
}
