package Tomato_live.realworld;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/real/partner/restaurants/{restaurantId}/orders")
@ConditionalOnProperty(
    prefix = "tomato.real-world",
    name = "commerce-enabled",
    havingValue = "true"
)
public class RealRestaurantOrderController {

    private final RealRestaurantOrderService service;

    public RealRestaurantOrderController(
            RealRestaurantOrderService service
    ) {
        this.service = service;
    }

    @GetMapping
    public List<RealRestaurantOrderService.OrderView> orders(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID restaurantId,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.orders(
            jwt, restaurantId, limit, offset
        );
    }

    @PostMapping("/{orderId}/action")
    public RealRestaurantOrderService.ActionResult action(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID restaurantId,
            @PathVariable UUID orderId,
            @RequestBody RealRestaurantOrderService.ActionRequest request
    ) {
        return service.action(
            jwt, restaurantId, orderId, request
        );
    }
}
