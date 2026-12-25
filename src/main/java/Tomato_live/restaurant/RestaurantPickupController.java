package Tomato_live.restaurant;

import Tomato_live.kitchen.MultiRestaurantKitchenService;

import jakarta.validation.Valid;

import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController

@RequestMapping("/api/restaurants/me/pickups")

@PreAuthorize("hasRole('RESTAURANT')")

public class RestaurantPickupController {

    private final MultiRestaurantKitchenService kitchenService;


    public RestaurantPickupController(

            MultiRestaurantKitchenService kitchenService

    ) {

        this.kitchenService =
                kitchenService;
    }


    // ==========================================
    // GET RESTAURANT PICKUP ORDERS
    // ==========================================

    @GetMapping
    public PickupListResponse getPickupOrders(

            @AuthenticationPrincipal
            Jwt jwt,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "30")
            int size

    ) {

        UUID restaurantId =

                requireRestaurant(jwt);

        List<MultiRestaurantKitchenService.KitchenPickupView>
                pickups =

                kitchenService.getRestaurantPickups(

                        restaurantId,

                        page,

                        size
                );

        return new PickupListResponse(

                pickups,

                page,

                size
        );
    }


    // ==========================================
    // UPDATE INDIVIDUAL RESTAURANT STATUS
    // ==========================================

    @PostMapping("/{orderId}/status")
    public MultiRestaurantKitchenService.PickupUpdate
    updatePickupStatus(

            @PathVariable
            UUID orderId,

            @Valid
            @RequestBody
            UpdatePickupRequest request,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        UUID restaurantId =

                requireRestaurant(jwt);

        return switch (request.status()) {

            case ACCEPTED ->

                    kitchenService.acceptRestaurantOrder(

                            orderId,

                            restaurantId
                    );

            case READY ->

                    kitchenService.markRestaurantReady(

                            orderId,

                            restaurantId
                    );
        };
    }


    // ==========================================
    // ROLE AND JWT VALIDATION
    // ==========================================

    private UUID requireRestaurant(

            Jwt jwt

    ) {

        if (jwt == null) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Authentication required"
            );
        }

        if (!"RESTAURANT".equals(

                jwt.getClaimAsString("role")

        )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Restaurant account required"
            );
        }

        try {

            return UUID.fromString(

                    jwt.getSubject()
            );

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Invalid authentication subject"
            );
        }
    }


    // ==========================================
    // REQUEST AND RESPONSE MODELS
    // ==========================================

    public enum PickupKitchenStatus {

        ACCEPTED,

        READY
    }


    public record UpdatePickupRequest(

            @NotNull

            PickupKitchenStatus status

    ) {}


    public record PickupListResponse(

            List<MultiRestaurantKitchenService.KitchenPickupView>
                    pickups,

            int page,

            int size

    ) {}
}