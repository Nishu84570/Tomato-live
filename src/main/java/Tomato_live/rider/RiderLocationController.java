package Tomato_live.rider;

import Tomato_live.rider.dto.LocationRequest;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/riders")
public class RiderLocationController {

    private final RiderLocationService riderLocationService;

    public RiderLocationController(
            RiderLocationService riderLocationService
    ) {

        this.riderLocationService = riderLocationService;
    }

    @PostMapping("/{id}/location")
    public ResponseEntity<RiderLocationService.RiderLocation>
    updateLocation(

            @PathVariable("id") UUID id,

            @Valid @RequestBody LocationRequest request,

            @AuthenticationPrincipal Jwt jwt
    ) {

        if (!"RIDER".equals(
                jwt.getClaimAsString("role")
        )) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only riders can update location"
            );
        }

        if (!id.toString().equals(jwt.getSubject())) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Cannot update another rider's location"
            );
        }

        return ResponseEntity.ok(

                riderLocationService.updateLocation(
                        id,
                        request
                )
        );
    }
}