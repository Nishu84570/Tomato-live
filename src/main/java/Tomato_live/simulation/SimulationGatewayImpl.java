package Tomato_live.simulation;

import Tomato_live.dispatch.DeliveryPoolPolicy;
import Tomato_live.dispatch.RiderOfferService;

import Tomato_live.order.DeliveryConfirmationService;
import Tomato_live.order.OrderPickupRouteService;
import Tomato_live.order.OrderService;
import Tomato_live.order.OrderStatus;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.dto.LocationRequest;

import Tomato_live.security.JwtService;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.Optional;
import java.util.UUID;

@Service
@Transactional(

        propagation =
                Propagation.MANDATORY
)
public class SimulationGatewayImpl

        implements AutonomousRiderService.SimulationGateway {

    private final JdbcTemplate jdbc;

    private final SimulationProperties properties;

    private final UserRepository userRepository;

    private final RiderLocationService locationService;

    private final RiderOfferService riderOfferService;

    private final OrderService orderService;

    private final JwtService jwtService;

    private final JwtDecoder jwtDecoder;

    private final DeliveryConfirmationService confirmationService;

    private final OrderPickupRouteService routeService;


    public SimulationGatewayImpl(

            JdbcTemplate jdbc,

            SimulationProperties properties,

            UserRepository userRepository,

            RiderLocationService locationService,

            RiderOfferService riderOfferService,

            OrderService orderService,

            JwtService jwtService,

            JwtDecoder jwtDecoder,

            DeliveryConfirmationService confirmationService,

            OrderPickupRouteService routeService

    ) {

        this.jdbc = jdbc;

        this.properties = properties;

        this.userRepository = userRepository;

        this.locationService = locationService;

        this.riderOfferService = riderOfferService;

        this.orderService = orderService;

        this.jwtService = jwtService;

        this.jwtDecoder = jwtDecoder;

        this.confirmationService = confirmationService;

        this.routeService = routeService;
    }


    // ==========================================
    // PUBLISH GPS LOCATION
    // ==========================================

    @Override
    public void publishLocation(

            UUID riderId,

            double lat,

            double lng

    ) {

        requireEnabledSimulationRider(riderId);

        locationService.updateLocation(

                riderId,

                new LocationRequest(

                        lat,

                        lng
                )
        );
    }


    // ==========================================
    // FIND PENDING OFFER
    // ==========================================

    @Override
    public Optional<AutonomousRiderService.PendingOffer>
    findPendingDemoOffer(

            UUID riderId

    ) {

        requireEnabledSimulationRider(riderId);

        return jdbc.query(

                """
                SELECT

                    ro.id AS offer_id,

                    ro.order_id,

                    ro.created_at,

                    ro.expires_at

                FROM rider_offers ro

                JOIN orders o

                    ON o.id = ro.order_id

                JOIN users restaurant

                    ON restaurant.id = o.restaurant_id

                WHERE ro.rider_id = ?

                  AND ro.status = 'PENDING'

                  AND ro.expires_at >
                      clock_timestamp()

                  AND o.status = 'READY'

                  AND o.rider_id IS NULL

                  AND
                """

                + DeliveryPoolPolicy.DEMO_ORDER_SQL

                + """
                ORDER BY ro.created_at ASC

                LIMIT 1
                """,

                (rs, rowNum) ->

                        new AutonomousRiderService.PendingOffer(

                                rs.getObject(

                                        "offer_id",

                                        UUID.class
                                ),

                                rs.getObject(

                                        "order_id",

                                        UUID.class
                                ),

                                rs.getObject(

                                        "created_at",

                                        OffsetDateTime.class

                                ).toInstant(),

                                rs.getObject(

                                        "expires_at",

                                        OffsetDateTime.class

                                ).toInstant()
                        ),

                riderId

        ).stream().findFirst();
    }


    // ==========================================
    // ACCEPT RIDER OFFER
    // ==========================================

    @Override
    public void acceptOffer(

            UUID riderId,

            UUID offerId

    ) {

        User rider =

                requireEnabledSimulationRider(

                        riderId
                );

        Boolean allowed = jdbc.queryForObject(

                """
                SELECT EXISTS (

                    SELECT 1

                    FROM rider_offers ro

                    JOIN orders o

                        ON o.id = ro.order_id

                    JOIN users restaurant

                        ON restaurant.id = o.restaurant_id

                    WHERE ro.id = ?

                      AND ro.rider_id = ?

                      AND ro.status = 'PENDING'

                      AND ro.expires_at >
                          clock_timestamp()

                      AND o.status = 'READY'

                      AND o.rider_id IS NULL

                      AND
                """

                + DeliveryPoolPolicy.DEMO_ORDER_SQL

                + """
                )
                """,

                Boolean.class,

                offerId,

                riderId
        );

        if (!Boolean.TRUE.equals(allowed)) {

            throw conflict(

                    "Demo rider offer is no longer available"
            );
        }

        riderOfferService.acceptOffer(

                riderId,

                offerId,

                createInternalRiderJwt(rider)
        );
    }


    // ==========================================
    // FIND ASSIGNED DELIVERY
    //
    // Select next incomplete pickup stop.
    // ==========================================

    @Override
    public Optional<AutonomousRiderService.DeliveryTask>
    findAssignedDemoOrder(

            UUID riderId

    ) {

        requireEnabledSimulationRider(riderId);

        return jdbc.query(

                """
                SELECT

                    o.id,

                    CASE

                        WHEN o.status = 'PICKED_UP'

                         AND dc.arrived_at IS NOT NULL

                         AND dc.verified_at IS NULL

                        THEN 'AWAITING_CONFIRMATION'

                        ELSE o.status

                    END AS delivery_status,


                    COALESCE(

                        next_stop.pickup_lat,

                        o.pickup_lat

                    ) AS pickup_lat,


                    COALESCE(

                        next_stop.pickup_lng,

                        o.pickup_lng

                    ) AS pickup_lng,


                    o.delivery_lat,

                    o.delivery_lng,

                    next_stop.stop_no,

                    o.assigned_at

                FROM orders o

                JOIN users restaurant

                    ON restaurant.id = o.restaurant_id

                LEFT JOIN delivery_confirmations dc

                    ON dc.order_id = o.id

                   AND dc.rider_id = o.rider_id

                LEFT JOIN LATERAL (

                    SELECT

                        s.stop_no,

                        s.pickup_lat,

                        s.pickup_lng

                    FROM order_pickup_stops s

                    WHERE s.order_id = o.id

                      AND s.collected_at IS NULL

                    ORDER BY s.stop_no

                    LIMIT 1

                ) next_stop ON TRUE

                WHERE o.rider_id = ?

                  AND o.status IN (

                        'READY',

                        'PICKED_UP'
                  )

                  AND
                """

                + DeliveryPoolPolicy.DEMO_ORDER_SQL

                + """

                ORDER BY

                    CASE

                        WHEN o.status = 'PICKED_UP'

                         AND dc.arrived_at IS NOT NULL

                         AND dc.verified_at IS NULL

                        THEN 0

                        WHEN o.status = 'PICKED_UP'

                        THEN 1

                        ELSE 2

                    END,

                    o.created_at ASC

                LIMIT 1
                """,

                (rs, rowNum) -> {

                    var status =

                            switch (

                                    rs.getString(

                                            "delivery_status"
                                    )
                            ) {

                                case "READY" ->

                                        AutonomousRiderService
                                                .DeliveryStatus.READY;

                                case "PICKED_UP" ->

                                        AutonomousRiderService
                                                .DeliveryStatus.PICKED_UP;

                                case "AWAITING_CONFIRMATION" ->

                                        AutonomousRiderService
                                                .DeliveryStatus
                                                .AWAITING_CONFIRMATION;

                                default ->

                                        AutonomousRiderService
                                                .DeliveryStatus.TERMINAL;
                            };

                    OffsetDateTime assigned =

                            rs.getObject(

                                    "assigned_at",

                                    OffsetDateTime.class
                            );

                    Instant assignedAt =

                            assigned == null

                                    ? null

                                    : assigned.toInstant();

                    return new AutonomousRiderService.DeliveryTask(

                            rs.getObject(

                                    "id",

                                    UUID.class
                            ),

                            status,

                            rs.getDouble("pickup_lat"),

                            rs.getDouble("pickup_lng"),

                            rs.getDouble("delivery_lat"),

                            rs.getDouble("delivery_lng"),

                            rs.getObject(

                                    "stop_no",

                                    Integer.class
                            ),

                            assignedAt
                    );
                },

                riderId

        ).stream().findFirst();
    }


    // ==========================================
    // COMPLETE RESTAURANT PICKUP
    // ==========================================

    @Override
    public void markPickedUp(

            UUID riderId,

            UUID orderId

    ) {

        User rider =

                requireEnabledSimulationRider(

                        riderId
                );

        validateAssignedDemoOrder(

                riderId,

                orderId,

                OrderStatus.READY
        );


        // ======================================
        // MULTI-RESTAURANT PICKUP
        // ======================================

        if (routeService.hasPickupRoute(

                orderId

        )) {

            var nextStop =

                    routeService.getNextStop(

                            orderId
                    );

            if (nextStop.isPresent()) {

                routeService.collectStop(

                        orderId,

                        riderId,

                        nextStop.get().stopNo()
                );
            }


            // More restaurants still pending.
            // Parent order must remain READY.

            if (!routeService.allCollected(

                    orderId

            )) {

                return;
            }
        }


        // ======================================
        // FINAL PICKUP COMPLETED
        // ======================================

        orderService.updateStatus(

                orderId,

                OrderStatus.PICKED_UP,

                createInternalRiderJwt(rider)
        );
    }


    // ==========================================
    // MARK CUSTOMER ARRIVAL
    //
    // OTP verification still required.
    // ==========================================

    @Override
    public void markDelivered(

            UUID riderId,

            UUID orderId

    ) {

        requireEnabledSimulationRider(

                riderId
        );

        validateAssignedDemoOrder(

                riderId,

                orderId,

                OrderStatus.PICKED_UP
        );

        if (routeService.hasPickupRoute(orderId)

                && !routeService.allCollected(orderId)) {

            throw conflict(

                    "Complete all restaurant pickups before delivery"
            );
        }

        confirmationService.markArrived(

                orderId,

                riderId
        );
    }


    // ==========================================
    // VALIDATE SIMULATION RIDER
    // ==========================================

    private User requireEnabledSimulationRider(

            UUID riderId

    ) {

        if (!properties.isEnabled()) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Delivery simulation is disabled"
            );
        }

        if (riderId == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Rider ID is required"
            );
        }

        Boolean enabled = jdbc.queryForObject(

                """
                SELECT EXISTS (

                    SELECT 1

                    FROM simulated_riders s

                    JOIN users u

                        ON u.id = s.rider_id

                    WHERE s.rider_id = ?

                      AND s.enabled = TRUE

                      AND u.enabled = TRUE

                      AND u.role = 'RIDER'

                      AND u.email LIKE
                          'demo-rider-%@tomato.invalid'
                )
                """,

                Boolean.class,

                riderId
        );

        if (!Boolean.TRUE.equals(enabled)) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Unauthorized simulation rider"
            );
        }

        User rider =

                userRepository.findById(riderId)

                        .orElseThrow(

                                () -> new ResponseStatusException(

                                        HttpStatus.NOT_FOUND,

                                        "Simulation rider not found"
                                )
                        );

        if (!rider.isEnabled()

                || rider.getRole() != Role.RIDER

                || !DeliveryPoolPolicy.reserved(

                        rider.getEmail(),

                        "demo-rider-"
                )) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "Invalid simulation rider account"
            );
        }

        return rider;
    }


    // ==========================================
    // VALIDATE ASSIGNED ORDER
    // ==========================================

    private void validateAssignedDemoOrder(

            UUID riderId,

            UUID orderId,

            OrderStatus expectedStatus

    ) {

        Boolean allowed = jdbc.queryForObject(

                """
                SELECT EXISTS (

                    SELECT 1

                    FROM orders o

                    JOIN users restaurant

                        ON restaurant.id = o.restaurant_id

                    WHERE o.id = ?

                      AND o.rider_id = ?

                      AND o.status = ?

                      AND
                """

                + DeliveryPoolPolicy.DEMO_ORDER_SQL

                + """
                )
                """,

                Boolean.class,

                orderId,

                riderId,

                expectedStatus.name()
        );

        if (!Boolean.TRUE.equals(allowed)) {

            throw conflict(

                    "Demo order is unavailable for this transition"
            );
        }
    }


    // ==========================================
    // INTERNAL RIDER JWT
    // ==========================================

    private Jwt createInternalRiderJwt(

            User rider

    ) {

        return jwtDecoder.decode(

                jwtService.generateToken(rider)
        );
    }


    private ResponseStatusException conflict(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.CONFLICT,

                message
        );
    }
}