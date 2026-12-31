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
public class RealRiderPartnerController {

    private final RealRiderPartnerService service;

    public RealRiderPartnerController(RealRiderPartnerService service) {
        this.service = service;
    }

    @PostMapping("/api/real/rider/applications")
    public RealRiderPartnerService.Partner apply(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody RealRiderPartnerService.ApplyRequest request) {

        return service.apply(jwt, request);
    }

    @GetMapping("/api/real/rider/applications")
    public List<RealRiderPartnerService.Partner> applications(
            @AuthenticationPrincipal Jwt jwt) {

        return service.myApplications(jwt);
    }

    @PostMapping("/api/real/rider/availability")
    public RealRiderPartnerService.Partner availability(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody RealRiderPartnerService.AvailabilityRequest request) {

        return service.availability(jwt, request);
    }

    @GetMapping("/api/admin/real-riders/applications")
    @PreAuthorize("hasRole('ADMIN')")
    public List<RealRiderPartnerService.Partner> queue(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "PENDING") String status,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(defaultValue = "0") int offset) {

        return service.reviewQueue(jwt, status, limit, offset);
    }

    @PostMapping("/api/admin/real-riders/applications/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public RealRiderPartnerService.Partner review(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody RealRiderPartnerService.ReviewRequest request) {

        return service.review(jwt, id, request);
    }
}