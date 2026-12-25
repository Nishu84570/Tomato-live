package Tomato_live.restaurant;

import Tomato_live.order.OrderPickupRouteService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class CatalogCheckoutService {

    private static final BigDecimal MAX_TOTAL =

            new BigDecimal("9999999999.99");

    private final RestaurantSelectionService selectionService;

    private final MultiRestaurantPlanner planner;

    private final OrderPickupRouteService routeService;

    private final MenuCatalogRepository menuRepository;

    private final JdbcTemplate jdbc;

    private final boolean multiRestaurantEnabled;


    // ==========================================
    // MAIN SPRING CONSTRUCTOR
    // ==========================================

    @Autowired
    public CatalogCheckoutService(

            RestaurantSelectionService selectionService,

            JdbcTemplate jdbc,

            MultiRestaurantPlanner planner,

            OrderPickupRouteService routeService,

            MenuCatalogRepository menuRepository,

            @Value("${tomato.checkout.multi-restaurant-enabled:false}")
            boolean multiRestaurantEnabled

    ) {

        this.selectionService = selectionService;

        this.jdbc = jdbc;

        this.planner = planner;

        this.routeService = routeService;

        this.menuRepository = menuRepository;

        this.multiRestaurantEnabled =
                multiRestaurantEnabled;
    }


    // ==========================================
    // EXISTING TEST CONSTRUCTOR
    // ==========================================

    public CatalogCheckoutService(

            RestaurantSelectionService selectionService,

            JdbcTemplate jdbc

    ) {

        this(

                selectionService,

                jdbc,

                null,

                null,

                null,

                false
        );
    }


    public boolean isMultiRestaurantEnabled() {

        return multiRestaurantEnabled;
    }


    // ==========================================
    // CREATE CHECKOUT QUOTE
    // ==========================================

    @Transactional(readOnly = true)
    public RestaurantSelectionService.RestaurantQuote
    createQuote(

            UUID preferredRestaurantId,

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems,

            double deliveryLat,

            double deliveryLng

    ) {

        if (!multiRestaurantEnabled

                || preferredRestaurantId != null) {

            return selectionService.selectRestaurant(

                    preferredRestaurantId,

                    requestedItems,

                    deliveryLat,

                    deliveryLng
            );
        }

        PickupPlan plan = planner.plan(

                requestedItems,

                deliveryLat,

                deliveryLng
        );

        return convertPlanToQuote(plan);
    }


    // ==========================================
    // CONFIRM CHECKOUT QUOTE
    // ==========================================

    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public RestaurantSelectionService.RestaurantQuote
    confirmQuote(

            UUID restaurantId,

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems,

            double deliveryLat,

            double deliveryLng,

            BigDecimal expectedTotal

    ) {

        if (restaurantId == null) {

            throw badRequest(

                    "Restaurant quote must be confirmed before checkout"
            );
        }

        if (expectedTotal == null

                || expectedTotal.signum() <= 0) {

            throw badRequest(

                    "A valid confirmed order total is required"
            );
        }

        RestaurantSelectionService.RestaurantQuote quote;

        if (multiRestaurantEnabled

                && containsMultipleRestaurants(
                        requestedItems
                )) {

            PickupPlan plan = planner.confirm(

                    restaurantId,

                    requestedItems,

                    deliveryLat,

                    deliveryLng,

                    expectedTotal
            );

            quote = convertPlanToQuote(plan);

        } else {

            quote = selectionService.selectRestaurant(

                    restaurantId,

                    requestedItems,

                    deliveryLat,

                    deliveryLng
            );
        }

        if (quote.total().compareTo(expectedTotal) != 0) {

            throw conflict(

                    "Food prices have changed. Request a new quote"
            );
        }

        if (quote.total().compareTo(MAX_TOTAL) > 0) {

            throw badRequest(

                    "Order total exceeds the supported limit"
            );
        }

        return quote;
    }


    // ==========================================
    // DETECT MULTIPLE RESTAURANTS
    // ==========================================

    private boolean containsMultipleRestaurants(

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems

    ) {

        if (requestedItems == null

                || requestedItems.isEmpty()

                || requestedItems.size() > 50) {

            throw badRequest(
                    "Invalid checkout items"
            );
        }

        Set<UUID> itemIds =
                new HashSet<>();

        for (var item : requestedItems) {

            if (item == null

                    || item.menuItemId() == null

                    || item.quantity() < 1

                    || item.quantity() > 50) {

                throw badRequest(
                        "Invalid food item or quantity"
                );
            }

            itemIds.add(
                    item.menuItemId()
            );
        }

        List<MenuItem> items =
                menuRepository.findByIds(itemIds);

        if (items.size() != itemIds.size()) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "One or more food items do not exist"
            );
        }

        return items.stream()

                .map(MenuItem::restaurantId)

                .distinct()

                .limit(2)

                .count() > 1;
    }


    // ==========================================
    // CONVERT PICKUP PLAN TO EXISTING QUOTE
    // ==========================================

    private RestaurantSelectionService.RestaurantQuote
    convertPlanToQuote(

            PickupPlan plan

    ) {

        PickupPlan.Stop first =
                plan.firstStop();

        List<RestaurantSelectionService.SelectedItem>
                selectedItems =

                plan.items()

                        .stream()

                        .map(item ->

                                new RestaurantSelectionService
                                        .SelectedItem(

                                        item.menuItemId(),

                                        item.foodKey(),

                                        item.name(),

                                        item.quantity(),

                                        item.unitPrice(),

                                        item.subtotal()
                                )
                        )

                        .toList();

        String restaurantName =
                first.restaurantName();

        double score =

                plan.preparationSeconds()

                        + plan.plannedDistanceKm()
                        / 22.0 * 3600.0

                        + plan.total().doubleValue() * 1.2;

        return new RestaurantSelectionService.RestaurantQuote(

                first.restaurantId(),

                restaurantName,

                first.pickupLat(),

                first.pickupLng(),

                plan.autoManaged(),

                plan.total(),

                plan.preparationSeconds(),

                plan.plannedDistanceKm(),

                0,

                score,

                selectedItems,

                plan.multiRestaurant()

                        ? plan

                        : null
        );
    }


    // ==========================================
    // SAVE ORDER ITEMS AND PICKUP PLAN
    // ==========================================

    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public void saveOrderSnapshots(

            UUID orderId,

            RestaurantSelectionService.RestaurantQuote quote

    ) {

        Object[] orderInformation =

                jdbc.queryForObject(

                        """
                        SELECT

                            restaurant_id,

                            total,

                            status

                        FROM orders

                        WHERE id = ?

                        FOR UPDATE
                        """,

                        (rs, rowNum) -> new Object[]{

                                rs.getObject(

                                        "restaurant_id",

                                        UUID.class
                                ),

                                rs.getBigDecimal("total"),

                                rs.getString("status")
                        },

                        orderId
                );

        if (orderInformation == null

                || !quote.restaurantId().equals(

                        orderInformation[0]
                )

                || quote.total().compareTo(

                        (BigDecimal) orderInformation[1]

                ) != 0

                || !"PLACED".equals(

                        orderInformation[2]
                )) {

            throw new IllegalStateException(

                    "Order and checkout quote do not match"
            );
        }


        // ======================================
        // SAVE ITEM SNAPSHOTS
        // ======================================

        for (var item : quote.items()) {

            jdbc.update(

                    """
                    INSERT INTO order_items (

                        order_id,

                        menu_item_id,

                        food_key,

                        item_name,

                        quantity,

                        unit_price,

                        subtotal
                    )

                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """,

                    orderId,

                    item.menuItemId(),

                    item.foodKey(),

                    item.name(),

                    item.quantity(),

                    item.unitPrice(),

                    item.subtotal()
            );
        }


        // ======================================
        // SAVE PREPARATION TIME
        // ======================================

        int updated = jdbc.update(

                """
                UPDATE orders

                SET planned_preparation_seconds = ?

                WHERE id = ?

                  AND status = 'PLACED'
                """,

                quote.preparationSeconds(),

                orderId
        );

        if (updated != 1) {

            throw new IllegalStateException(

                    "Unable to save order preparation plan"
            );
        }


        // ======================================
        // SAVE MULTI-RESTAURANT PICKUP ROUTE
        // ======================================

        if (quote.isMultiRestaurant()) {

            if (!multiRestaurantEnabled

                    || routeService == null) {

                throw conflict(

                        "Multi-restaurant checkout is unavailable"
                );
            }

            routeService.saveRoute(

                    orderId,

                    quote.pickupPlan()
            );
        }
    }


    // ==========================================
    // BUILD ORDER DESCRIPTION
    // ==========================================

    public String buildOrderDescription(

            RestaurantSelectionService.RestaurantQuote quote

    ) {

        String description = quote.items()

                .stream()

                .map(item ->

                        item.quantity()

                                + " x "

                                + item.name()
                )

                .reduce(

                        (first, second) ->

                                first + ", " + second
                )

                .orElse("Food order");

        return description.length() > 500

                ? description.substring(0, 500)

                : description;
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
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