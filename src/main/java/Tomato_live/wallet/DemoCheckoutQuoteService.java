package Tomato_live.wallet;

import Tomato_live.restaurant.CatalogCheckoutService;
import Tomato_live.restaurant.RestaurantSelectionService;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Service;

import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class DemoCheckoutQuoteService {

    private final JdbcTemplate jdbc;

    private final CatalogCheckoutService checkoutService;

    public DemoCheckoutQuoteService(

            JdbcTemplate jdbc,

            CatalogCheckoutService checkoutService

    ) {

        this.jdbc = jdbc;

        this.checkoutService = checkoutService;
    }


    // ==========================================
    // CREATE SIMULATED DELIVERY QUOTE
    // ==========================================

    public Result createQuote(

            List<RestaurantSelectionService.RequestedItem>
                    items

    ) {

        if (items == null

                || items.isEmpty()

                || items.size() > 50) {

            throw badRequest(
                    "Invalid checkout items"
            );
        }

        List<UUID> originalItemIds =

                items.stream()

                        .map(

                                RestaurantSelectionService
                                        .RequestedItem
                                        ::menuItemId
                        )

                        .distinct()

                        .toList();

        Map<UUID, String> originalFoodKeys =
                new HashMap<>();

        String originalMenuSql =

                """
                SELECT id, food_key

                FROM menu_items

                WHERE id IN (
                """

                + placeholders(
                        originalItemIds.size()
                )

                + ")";

        jdbc.query(

                originalMenuSql,

                rs -> {

                    originalFoodKeys.put(

                            rs.getObject(
                                    "id",
                                    UUID.class
                            ),

                            rs.getString("food_key")
                    );
                },

                originalItemIds.toArray()
        );

        if (originalFoodKeys.size() != originalItemIds.size()) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "One or more food items do not exist"
            );
        }

        Set<String> foodKeys =

                new LinkedHashSet<>(

                        originalFoodKeys.values()
                );


        // ======================================
        // TRY SINGLE RESTAURANT FIRST
        // ======================================

        List<DemoRestaurant> fullCartRestaurants =

                findFullCartRestaurants(foodKeys);

        for (DemoRestaurant restaurant : fullCartRestaurants) {

            Map<String, UUID> selectedMenuIds =

                    findRestaurantMenuIds(

                            restaurant.id(),

                            foodKeys
                    );

            if (!selectedMenuIds.keySet()

                    .containsAll(foodKeys)) {

                continue;
            }

            List<RestaurantSelectionService.RequestedItem>
                    selectedItems =

                    items.stream()

                            .map(item ->

                                    new RestaurantSelectionService
                                            .RequestedItem(

                                            selectedMenuIds.get(

                                                    originalFoodKeys.get(

                                                            item.menuItemId()
                                                    )
                                            ),

                                            item.quantity()
                                    )
                            )

                            .toList();

            double simulatedLat =

                    simulatedLatitude(
                            restaurant.latitude()
                    );

            double simulatedLng =
                    restaurant.longitude();

            try {

                var quote = checkoutService.createQuote(

                        restaurant.id(),

                        selectedItems,

                        simulatedLat,

                        simulatedLng
                );

                return new Result(

                        quote,

                        simulatedLat,

                        simulatedLng
                );

            } catch (ResponseStatusException exception) {

                if (exception.getStatusCode().value() != 409) {

                    throw exception;
                }
            }
        }


        // ======================================
        // MULTI-RESTAURANT FALLBACK
        // ======================================

        if (checkoutService.isMultiRestaurantEnabled()) {

            List<DemoRestaurant> anchors =

                    findDemoAnchors(foodKeys);

            for (DemoRestaurant anchor : anchors) {

                double simulatedLat =

                        simulatedLatitude(
                                anchor.latitude()
                        );

                double simulatedLng =
                        anchor.longitude();

                try {

                    var quote =

                            checkoutService.createQuote(

                                    null,

                                    items,

                                    simulatedLat,

                                    simulatedLng
                            );

                    /*
                     * A simulated multi-restaurant delivery
                     * can only use automatically managed
                     * restaurants.
                     */

                    if (!quote.isMultiRestaurant()

                            || !quote.autoManaged()) {

                        continue;
                    }

                    return new Result(

                            quote,

                            simulatedLat,

                            simulatedLng
                    );

                } catch (ResponseStatusException exception) {

                    if (exception.getStatusCode().value() != 409) {

                        throw exception;
                    }
                }
            }
        }

        throw new ResponseStatusException(

                HttpStatus.CONFLICT,

                "No available restaurant can currently fulfill the complete order"
        );
    }


    // ==========================================
    // RESTAURANTS SUPPORTING COMPLETE CART
    // ==========================================

    private List<DemoRestaurant> findFullCartRestaurants(

            Set<String> foodKeys

    ) {

        String sql =

                """
                SELECT

                    r.user_id,

                    r.lat,

                    r.lng

                FROM restaurant_profiles r

                JOIN users u

                    ON u.id = r.user_id

                JOIN menu_items m

                    ON m.restaurant_id = r.user_id

                WHERE r.auto_managed = TRUE

                  AND r.accepting_orders = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'

                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                  AND m.available = TRUE

                  AND m.food_key IN (
                """

                + placeholders(foodKeys.size())

                + """
                )

                GROUP BY

                    r.user_id,

                    r.lat,

                    r.lng

                HAVING COUNT(DISTINCT m.food_key) = ?

                ORDER BY

                    (
                        SELECT MAX(o.created_at)

                        FROM orders o

                        WHERE o.restaurant_id = r.user_id

                    ) ASC NULLS FIRST,

                    random()
                """;

        List<Object> arguments =
                new ArrayList<>(foodKeys);

        arguments.add(
                foodKeys.size()
        );

        return jdbc.query(

                sql,

                (rs, rowNum) ->

                        new DemoRestaurant(

                                rs.getObject(

                                        "user_id",

                                        UUID.class
                                ),

                                rs.getDouble("lat"),

                                rs.getDouble("lng")
                        ),

                arguments.toArray()
        );
    }


    // ==========================================
    // GET SELECTED MENU ITEM IDS
    // ==========================================

    private Map<String, UUID> findRestaurantMenuIds(

            UUID restaurantId,

            Set<String> foodKeys

    ) {

        String sql =

                """
                SELECT

                    id,

                    food_key

                FROM menu_items

                WHERE restaurant_id = ?

                  AND available = TRUE

                  AND food_key IN (
                """

                + placeholders(foodKeys.size())

                + ")";

        List<Object> arguments =
                new ArrayList<>();

        arguments.add(restaurantId);

        arguments.addAll(foodKeys);

        Map<String, UUID> selected =
                new HashMap<>();

        jdbc.query(

                sql,

                rs -> {

                    selected.put(

                            rs.getString("food_key"),

                            rs.getObject(
                                    "id",
                                    UUID.class
                            )
                    );
                },

                arguments.toArray()
        );

        return selected;
    }


    // ==========================================
    // FIND SIMULATION ANCHORS
    // ==========================================

    private List<DemoRestaurant> findDemoAnchors(

            Set<String> foodKeys

    ) {

        String sql =

                """
                SELECT

                    r.user_id,

                    r.lat,

                    r.lng

                FROM restaurant_profiles r

                JOIN users u

                    ON u.id = r.user_id

                WHERE r.auto_managed = TRUE

                  AND r.accepting_orders = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'

                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                  AND EXISTS (

                    SELECT 1

                    FROM menu_items m

                    WHERE m.restaurant_id = r.user_id

                      AND m.available = TRUE

                      AND m.food_key IN (
                """

                + placeholders(foodKeys.size())

                + """
                      )
                  )

                ORDER BY

                    (
                        SELECT MAX(o.created_at)

                        FROM orders o

                        WHERE o.restaurant_id = r.user_id

                    ) ASC NULLS FIRST,

                    r.user_id
                """;

        return jdbc.query(

                sql,

                (rs, rowNum) ->

                        new DemoRestaurant(

                                rs.getObject(

                                        "user_id",

                                        UUID.class
                                ),

                                rs.getDouble("lat"),

                                rs.getDouble("lng")
                        ),

                foodKeys.toArray()
        );
    }


    private double simulatedLatitude(

            double restaurantLatitude

    ) {

        return restaurantLatitude > 89.99

                ? restaurantLatitude - 0.006

                : restaurantLatitude + 0.006;
    }


    private String placeholders(

            int count

    ) {

        return String.join(

                ",",

                Collections.nCopies(count, "?")
        );
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
    }


    private record DemoRestaurant(

            UUID id,

            double latitude,

            double longitude

    ) {}


    public record Result(

            RestaurantSelectionService.RestaurantQuote quote,

            double deliveryLat,

            double deliveryLng

    ) {}
}