package Tomato_live.rider;

import Tomato_live.order.OrderPickupRouteService;
import Tomato_live.order.OrderService;
import Tomato_live.order.OrderStatus;

import Tomato_live.order.dto.OrderResponse;

import org.springframework.http.HttpStatus;

import org.springframework.security.access.prepost.PreAuthorize;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController

@RequestMapping("/api/rider-dashboard/me/pickups")

@PreAuthorize("hasRole('RIDER')")

public class RiderPickupController {

    private final OrderPickupRouteService routeService;

    private final OrderService orderService;


    public RiderPickupController(

            OrderPickupRouteService routeService,

            OrderService orderService

    ) {

        this.routeService = routeService;

        this.orderService = orderService;
    }


    // ==========================================
    // GET CURRENT PICKUP ROUTE
    // ==========================================

    @GetMapping("/{orderId}")
    @Transactional(readOnly = true)
    public RiderPickupResponse getPickupRoute(

            @PathVariable
            UUID orderId,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        UUID riderId =

                requireRider(jwt);

        OrderResponse order =

                orderService.getOrder(

                        orderId,

                        jwt
                );

        validateAssignment(

                order,

                riderId
        );

        return buildResponse(order);
    }


    // ==========================================
    // CONFIRM RESTAURANT PICKUP
    //
    // Validates assigned rider,
    // correct pickup sequence and GPS.
    // ==========================================

    @PostMapping("/{orderId}/{stopNo}/collect")
    @Transactional
    public RiderPickupResponse collectPickup(

            @PathVariable
            UUID orderId,

            @PathVariable
            int stopNo,

            @AuthenticationPrincipal
            Jwt jwt

    ) {

        UUID riderId =

                requireRider(jwt);

        if (stopNo < 1

                || stopNo > 50) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid pickup stop number"
            );
        }

        OrderResponse order =

                orderService.getOrder(

                        orderId,

                        jwt
                );

        validateAssignment(

                order,

                riderId
        );

        if (!routeService.hasPickupRoute(

                orderId

        )) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "This order does not have a multi-restaurant pickup route"
            );
        }


        // ======================================
        // COLLECT CURRENT RESTAURANT
        // ======================================

        routeService.collectStop(

                orderId,

                riderId,

                stopNo
        );


        // Reload current parent status.

        OrderResponse current =

                orderService.getOrder(

                        orderId,

                        jwt
                );


        // ======================================
        // FINAL PICKUP
        // ======================================

        if (routeService.allCollected(

                orderId

        )

                && current.status()

                        == OrderStatus.READY) {

            current =

                    orderService.updateStatus(

                            orderId,

                            OrderStatus.PICKED_UP,

                            jwt
                    );
        }

        return buildResponse(current);
    }


    // ==========================================
    // BUILD RIDER RESPONSE
    // ==========================================

    private RiderPickupResponse buildResponse(

            OrderResponse order

    ) {

        List<OrderPickupRouteService.PickupStop> stops =

                routeService.getStops(

                        order.id()
                );

        int completed =

                (int) stops.stream()

                        .filter(

                                OrderPickupRouteService
                                        .PickupStop
                                        ::collected
                        )

                        .count();

        OrderPickupRouteService.PickupStop next =

                stops.stream()

                        .filter(

                                stop ->
                                        !stop.collected()
                        )

                        .findFirst()

                        .orElse(null);

        return new RiderPickupResponse(

                order.id(),

                order.status(),

                stops.size(),

                completed,

                next == null

                        ? null

                        : next.stopNo(),

                next == null

                        ? null

                        : next.restaurantName(),

                next == null

                        ? order.deliveryLat()

                        : next.pickupLat(),

                next == null

                        ? order.deliveryLng()

                        : next.pickupLng(),

                !stops.isEmpty()

                        && completed == stops.size(),

                stops
        );
    }


    // ==========================================
    // VERIFY ORDER ASSIGNMENT
    // ==========================================

    private void validateAssignment(

            OrderResponse order,

            UUID riderId

    ) {

        if (!riderId.equals(

                order.riderId()

        )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Order is not assigned to this rider"
            );
        }
    }


    // ==========================================
    // VERIFY RIDER ROLE
    // ==========================================

    private UUID requireRider(

            Jwt jwt

    ) {

        if (jwt == null) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Authentication required"
            );
        }

        if (!"RIDER".equals(

                jwt.getClaimAsString("role")

        )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Rider account required"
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
    // RESPONSE
    // ==========================================

    public record RiderPickupResponse(

            UUID orderId,

            OrderStatus orderStatus,

            int totalPickups,

            int completedPickups,

            Integer currentStopNumber,

            String currentRestaurantName,

            double targetLat,

            double targetLng,

            boolean allPickupsCompleted,

            List<OrderPickupRouteService.PickupStop>
                    pickupStops

    ) {}
}