package Tomato_live.operations;

import Tomato_live.dispatch.RiderOfferService;
import Tomato_live.dispatch.dto.OfferResponse;
import Tomato_live.order.Order;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.dto.OrderResponse;
import Tomato_live.restaurant.RestaurantProfile;
import Tomato_live.restaurant.RestaurantProfileRepository;
import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.rider.RiderLocationService;

import jakarta.persistence.EntityManager;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
public class ActorDashboardController {

    private static final int MAX_PAGE_SIZE = 100;

    private final EntityManager entityManager;
    private final RestaurantProfileRepository restaurantRepository;
    private final RiderProfileRepository riderRepository;
    private final RiderLocationService locationService;
    private final RiderOfferService offerService;
    private final JdbcTemplate jdbcTemplate;
    private final boolean simulationEnabled;

    public ActorDashboardController(
            EntityManager entityManager,
            RestaurantProfileRepository restaurantRepository,
            RiderProfileRepository riderRepository,
            RiderLocationService locationService,
            RiderOfferService offerService,
            JdbcTemplate jdbcTemplate,
            @Value("${tomato.simulation.enabled:false}")
            boolean simulationEnabled
    ) {
        this.entityManager = entityManager;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.locationService = locationService;
        this.offerService = offerService;
        this.jdbcTemplate = jdbcTemplate;
        this.simulationEnabled = simulationEnabled;
    }

    // ==========================================
    // RESTAURANT WORKSPACE
    // ==========================================

    @GetMapping("/api/restaurants/me/workspace")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Transactional(readOnly = true)
    public RestaurantWorkspace getRestaurantWorkspace(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {

        validatePagination(page, size);

        UUID restaurantId =
                UUID.fromString(jwt.getSubject());

        RestaurantProfile profile =
                restaurantRepository.findById(restaurantId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Restaurant profile not found"
                                )
                        );

        /*
         * Legacy dashboard handles orders without
         * a separate restaurant pickup plan.
         *
         * Orders containing pickup stops are handled
         * by the RestaurantPickupController.
         */

        List<Order> rows = entityManager.createNativeQuery(
                        """
                        SELECT o.*
                        FROM orders o
                        WHERE o.restaurant_id = :restaurantId

                          AND o.status IN (
                              'PLACED',
                              'ACCEPTED',
                              'READY'
                          )

                          AND NOT EXISTS (
                              SELECT 1
                              FROM order_pickup_stops p
                              WHERE p.order_id = o.id
                          )

                        ORDER BY o.created_at ASC, o.id ASC
                        """,
                        Order.class
                )
                .setParameter("restaurantId", restaurantId)
                .setFirstResult(page * size)
                .setMaxResults(size + 1)
                .getResultList();

        boolean hasNext = rows.size() > size;

        List<KitchenOrder> orders =
                rows.stream()
                        .limit(size)
                        .map(order -> new KitchenOrder(
                                OrderResponse.from(order),
                                order.isAutoManaged()
                        ))
                        .toList();

        return new RestaurantWorkspace(
                restaurantId,
                profile.getLat(),
                profile.getLng(),
                profile.isAcceptingOrders(),
                profile.isAutoManaged(),
                profile.getDefaultPrepSeconds(),
                orders,
                page,
                hasNext,
                Instant.now(),
                SimulationOverview.read(jdbcTemplate, restaurantId, simulationEnabled)
        );
    }

    // ==========================================
    // RIDER WORKSPACE
    // ==========================================

    @GetMapping("/api/rider-dashboard/me")
    @PreAuthorize("hasRole('RIDER')")
    @Transactional(readOnly = true)
    public RiderWorkspace getRiderWorkspace(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID riderId =
                UUID.fromString(jwt.getSubject());

        RiderProfile profile =
                riderRepository.findById(riderId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Rider profile not found"
                                )
                        );

        RiderLocationService.RiderLocation location =
                locationService.getLocation(riderId)
                        .orElse(null);

        List<Order> assignedOrders =
                entityManager.createQuery(
                                """
                                SELECT o
                                FROM FoodOrder o
                                WHERE o.riderId = :riderId
                                  AND o.status IN :statuses
                                ORDER BY o.createdAt ASC, o.id ASC
                                """,
                                Order.class
                        )
                        .setParameter("riderId", riderId)
                        .setParameter(
                                "statuses",
                                List.of(
                                        OrderStatus.READY,
                                        OrderStatus.PICKED_UP
                                )
                        )
                        .setMaxResults(MAX_PAGE_SIZE + 1)
                        .getResultList();

        boolean hasMoreOrders =
                assignedOrders.size() > MAX_PAGE_SIZE;

        List<OrderResponse> activeOrders =
                assignedOrders.stream()
                        .limit(MAX_PAGE_SIZE)
                        .map(OrderResponse::from)
                        .toList();

        List<OfferResponse.Details> offers =
                offerService.getOffers(riderId, jwt)
                        .offers()
                        .stream()
                        .map(offer ->
                                offerService.getOfferDetails(
                                        riderId,
                                        offer.offerId(),
                                        jwt
                                )
                        )
                        .toList();

        Boolean simulationRegistered =
                jdbcTemplate.queryForObject(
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

        boolean autonomousMode =
                simulationEnabled
                        && Boolean.TRUE.equals(
                                simulationRegistered
                        );

        return new RiderWorkspace(
                riderId,
                profile.getCapacity(),
                profile.getOccupiedSlots(),
                profile.getRemainingCapacity(),
                profile.isAvailable(),
                location != null && location.online(),
                autonomousMode,
                location,
                offers,
                activeOrders,
                hasMoreOrders,
                Instant.now(),
                SimulationOverview.read(jdbcTemplate, riderId, simulationEnabled)
        );
    }

    // ==========================================
    // PAGINATION VALIDATION
    // ==========================================

    private void validatePagination(int page, int size) {

        if (page < 0
                || page > 10000
                || size < 1
                || size > MAX_PAGE_SIZE) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }
    }

    // ==========================================
    // RESPONSE RECORDS
    // ==========================================

    public record KitchenOrder(
            OrderResponse order,
            boolean autoManaged
    ) {}

    public record RestaurantWorkspace(
            UUID restaurantId,
            double lat,
            double lng,
            boolean acceptingOrders,
            boolean autoManaged,
            int defaultPreparationSeconds,
            List<KitchenOrder> orders,
            int page,
            boolean hasNext,
            Instant observedAt,
            SimulationOverview simulationOverview
    ) {}

    public record RiderWorkspace(
            UUID riderId,
            int capacity,
            int occupiedSlots,
            int availableSlots,
            boolean available,
            boolean online,
            boolean autonomousMode,
            RiderLocationService.RiderLocation location,
            List<OfferResponse.Details> offers,
            List<OrderResponse> activeOrders,
            boolean hasMoreOrders,
            Instant observedAt,
            SimulationOverview simulationOverview
    ) {}
}