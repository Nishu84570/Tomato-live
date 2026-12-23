package Tomato_live.tracking;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderAuthorizationService;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.RiderLocationService.RiderLocation;

import Tomato_live.tracking.dto.TrackingResponse;

import org.springframework.http.HttpStatus;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class TrackingService {

    private final OrderRepository orderRepository;

    private final OrderAuthorizationService authorizationService;

    private final RiderLocationService locationService;

    private final EtaService etaService;


    public TrackingService(

            OrderRepository orderRepository,

            OrderAuthorizationService authorizationService,

            RiderLocationService locationService,

            EtaService etaService

    ) {

        this.orderRepository = orderRepository;

        this.authorizationService = authorizationService;

        this.locationService = locationService;

        this.etaService = etaService;
    }


    // Authorized tracking snapshot.

    @Transactional(readOnly = true)
    public TrackingResponse getTracking(

            UUID orderId,

            Jwt jwt

    ) {

        Order order = orderRepository

                .findById(orderId)

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Order not found"
                        )
                );

        authorizationService.validateReadAccess(

                order,

                jwt
        );

        Instant now = Instant.now();


        Optional<RiderLocation> riderLocation =

                Optional.empty();


        // Retrieve rider location only during active delivery.

        if (order.getRiderId() != null

                && !order.getStatus().isTerminal()) {

            riderLocation = locationService.getLocation(

                    order.getRiderId()
            );
        }


        EtaService.EtaEstimate eta =

                etaService.calculate(

                        order,

                        riderLocation,

                        now
                );


        TrackingResponse.Location riderPosition =

                riderLocation

                        .map(location ->

                                new TrackingResponse.Location(

                                        location.lat(),

                                        location.lng(),

                                        location.online(),

                                        location.lastSeen()
                                )
                        )

                        .orElse(null);


        return new TrackingResponse(

                order.getId(),

                order.getStatus(),

                order.getPaymentStatus(),

                order.getRiderId(),

                riderPosition,

                new TrackingResponse.LocationPoint(

                        order.getPickupLat(),

                        order.getPickupLng()
                ),

                new TrackingResponse.LocationPoint(

                        order.getDeliveryLat(),

                        order.getDeliveryLng()
                ),

                eta.minutes(),

                eta.seconds(),

                eta.distanceKm(),

                eta.estimatedDeliveryAt(),

                eta.source(),

                order.getPreparationDueAt(),

                order.getUpdatedAt(),

                now
        );
    }
}