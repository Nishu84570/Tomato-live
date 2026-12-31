package Tomato_live.realworld;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@ConditionalOnProperty(
    prefix = "tomato.real-world",
    name = "commerce-enabled",
    havingValue = "true"
)
public class RealRestaurantPartnerController {

    private final RealRestaurantPartnerService service;

    public RealRestaurantPartnerController(
            RealRestaurantPartnerService service
    ) {
        this.service = service;
    }

    @PostMapping("/api/real/partner/applications")
    public RealRestaurantPartnerService.Application apply(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody RealRestaurantPartnerService.ApplyRequest request
    ) {
        return service.apply(jwt, request);
    }

    @GetMapping("/api/real/partner/applications")
    public List<RealRestaurantPartnerService.Application> applications(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.myApplications(jwt);
    }

    @GetMapping("/api/admin/real-partners/applications")
    @PreAuthorize("hasRole('ADMIN')")
    public List<RealRestaurantPartnerService.Application> reviewQueue(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "PENDING") String status,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.reviewQueue(jwt, status, limit, offset);
    }

    @PostMapping("/api/admin/real-partners/applications/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public RealRestaurantPartnerService.Application review(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody RealRestaurantPartnerService.ReviewRequest request
    ) {
        return service.review(jwt, id, request);
    }

    @GetMapping("/api/real/partner/restaurants")
    public List<RealRestaurantPartnerService.PartnerRestaurant> restaurants(
            @AuthenticationPrincipal Jwt jwt
    ) {
        return service.restaurants(jwt);
    }

    @GetMapping("/api/real/partner/restaurants/{id}/menu")
    public List<RealRestaurantPartnerService.PartnerMenuItem> menu(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset
    ) {
        return service.menu(jwt, id, limit, offset);
    }

    @PostMapping("/api/real/partner/restaurants/{id}/menu")
    public RealRestaurantPartnerService.PartnerMenuItem addMenu(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody RealRestaurantPartnerService.MenuRequest request
    ) {
        return service.addMenu(jwt, id, request);
    }

    @PostMapping("/api/real/partner/restaurants/{id}/publish")
    public RealRestaurantPartnerService.PartnerRestaurant publish(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody RealRestaurantPartnerService.PublishRequest request
    ) {
        return service.publish(jwt, id, request);
    }
}
