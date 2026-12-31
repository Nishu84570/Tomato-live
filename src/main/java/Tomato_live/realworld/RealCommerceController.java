package Tomato_live.realworld;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/real")
@ConditionalOnProperty(
        prefix = "tomato.real-world",
        name = "commerce-enabled",
        havingValue = "true"
)
public class RealCommerceController {

    private final RealCommerceService service;

    public RealCommerceController(
            RealCommerceService service
    ) {
        this.service = service;
    }

    @GetMapping("/catalog/restaurants")
    public List<RealCommerceService.Restaurant> restaurants(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.restaurants(jwt, limit, offset);
    }

    @GetMapping("/catalog/restaurants/{id}/menu")
    public List<RealCommerceService.MenuItem> menu(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.menu(jwt, id, limit, offset);
    }

    @PostMapping("/orders")
    public ResponseEntity<RealCommerceService.OrderSummary> create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key,
            @RequestBody RealCommerceService.CreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createOrder(jwt, key, request));
    }

    @GetMapping("/orders")
    public List<RealCommerceService.OrderSummary> orders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.orders(jwt, limit, offset);
    }
}
