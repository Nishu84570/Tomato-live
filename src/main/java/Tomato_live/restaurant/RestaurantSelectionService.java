package Tomato_live.restaurant;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RestaurantSelectionService {

    private static final double MAX_DISTANCE_KM = 10.0;

    private static final double AVERAGE_SPEED_KMH = 20.0;

    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private final MenuCatalogRepository menuRepository;

    public RestaurantSelectionService(
            MenuCatalogRepository menuRepository
    ) {

        this.menuRepository = menuRepository;
    }


    // ==========================================
    // SINGLE RESTAURANT SELECTION
    // ==========================================

    @Transactional(readOnly = true)
    public RestaurantQuote selectRestaurant(

            UUID preferredRestaurantId,

            List<RequestedItem> requestedItems,

            double deliveryLat,

            double deliveryLng

    ) {

        validateLocation(
                deliveryLat,
                deliveryLng
        );

        if (requestedItems == null

                || requestedItems.isEmpty()

                || requestedItems.size() > 50) {

            throw badRequest(
                    "Provide between 1 and 50 food items"
            );
        }

        Set<UUID> requestedIds =
                new HashSet<>();

        for (RequestedItem item : requestedItems) {

            if (item == null

                    || item.menuItemId() == null

                    || item.quantity() < 1

                    || item.quantity() > 50) {

                throw badRequest(
                        "Invalid food item or quantity"
                );
            }

            requestedIds.add(
                    item.menuItemId()
            );
        }

        Map<UUID, MenuItem> originalItems =

                menuRepository.findByIds(requestedIds)

                        .stream()

                        .collect(

                                Collectors.toMap(

                                        MenuItem::id,

                                        Function.identity()
                                )
                        );

        if (originalItems.size() != requestedIds.size()) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "One or more food items do not exist"
            );
        }

        Map<String, Integer> quantities =
                new TreeMap<>();

        for (RequestedItem request : requestedItems) {

            MenuItem item =
                    originalItems.get(

                            request.menuItemId()
                    );

            if (preferredRestaurantId != null

                    && !preferredRestaurantId.equals(

                            item.restaurantId()
                    )) {

                throw badRequest(

                        "Food item does not belong to the selected restaurant"
                );
            }

            int totalQuantity = quantities.merge(

                    item.foodKey(),

                    request.quantity(),

                    Integer::sum
            );

            if (totalQuantity > 50) {

                throw badRequest(

                        "Maximum quantity per dish is 50"
                );
            }
        }


        // ======================================
        // FIND RESTAURANT CANDIDATES
        // ======================================

        List<MenuCatalogRepository.RestaurantCandidate>
                candidates =

                menuRepository.findRestaurantCandidates(

                        quantities.keySet()
                );

        Map<UUID, List<
                MenuCatalogRepository.RestaurantCandidate
                >> groupedCandidates =

                candidates.stream()

                        .collect(

                                Collectors.groupingBy(

                                        candidate ->

                                                candidate.menuItem()

                                                        .restaurantId()
                                )
                        );

        List<RestaurantQuote> quotes =
                new ArrayList<>();

        for (var entry : groupedCandidates.entrySet()) {

            UUID restaurantId =
                    entry.getKey();

            if (preferredRestaurantId != null

                    && !preferredRestaurantId.equals(
                            restaurantId
                    )) {

                continue;
            }

            List<MenuCatalogRepository.RestaurantCandidate>
                    restaurantItems =
                    entry.getValue();

            Map<String, MenuItem> menu =

                    restaurantItems.stream()

                            .map(

                                    MenuCatalogRepository
                                            .RestaurantCandidate
                                            ::menuItem
                            )

                            .collect(

                                    Collectors.toMap(

                                            MenuItem::foodKey,

                                            Function.identity()
                                    )
                            );

            if (!menu.keySet().containsAll(

                    quantities.keySet()

            )) {

                continue;
            }

            var restaurant =
                    restaurantItems.getFirst();

            double distanceKm =

                    MultiRestaurantPlanner.distanceKm(

                            restaurant.lat(),

                            restaurant.lng(),

                            deliveryLat,

                            deliveryLng
                    );

            if (distanceKm > MAX_DISTANCE_KM) {

                continue;
            }


            // ==================================
            // BUILD RESTAURANT FOOD QUOTE
            // ==================================

            BigDecimal total =
                    BigDecimal.ZERO;

            int maximumPreparationTime = 0;

            List<SelectedItem> selectedItems =
                    new ArrayList<>();

            for (var requested : quantities.entrySet()) {

                MenuItem item =
                        menu.get(
                                requested.getKey()
                        );

                int quantity =
                        requested.getValue();

                BigDecimal subtotal =

                        item.price().multiply(

                                BigDecimal.valueOf(
                                        quantity
                                )
                        );

                total =
                        total.add(subtotal);

                maximumPreparationTime =

                        Math.max(

                                maximumPreparationTime,

                                item.preparationSeconds()
                        );

                selectedItems.add(

                        new SelectedItem(

                                item.id(),

                                item.foodKey(),

                                item.name(),

                                quantity,

                                item.price(),

                                subtotal
                        )
                );
            }

            int preparationSeconds =

                    Math.max(

                            maximumPreparationTime,

                            restaurant.defaultPreparationSeconds()
                    );

            long workloadDelay =

                    Math.min(

                            Math.max(

                                    0L,

                                    restaurant.activeOrders()

                            ) * 30L,

                            900L
                    );

            preparationSeconds =

                    (int) Math.min(

                            8100L,

                            Math.max(

                                    5L,

                                    preparationSeconds
                                            + workloadDelay
                            )
                    );

            double travelSeconds =

                    distanceKm

                            * ROAD_DISTANCE_FACTOR

                            / AVERAGE_SPEED_KMH

                            * 3600;

            double score =

                    preparationSeconds

                            + travelSeconds

                            + total.doubleValue() * 1.2;

            quotes.add(

                    new RestaurantQuote(

                            restaurantId,

                            restaurant.restaurantName(),

                            restaurant.lat(),

                            restaurant.lng(),

                            restaurant.autoManaged(),

                            total,

                            preparationSeconds,

                            Math.ceil(distanceKm * 100) / 100,

                            restaurant.activeOrders(),

                            score,

                            List.copyOf(selectedItems)
                    )
            );
        }

        return quotes.stream()

                .min(

                        Comparator

                                .comparingDouble(

                                        RestaurantQuote::score
                                )

                                .thenComparing(

                                        RestaurantQuote::total
                                )

                                .thenComparing(

                                        RestaurantQuote::restaurantId
                                )
                )

                .orElseThrow(

                        () -> new ResponseStatusException(

                                HttpStatus.CONFLICT,

                                "No available restaurant can fulfill the complete order"
                        )
                );
    }


    // ==========================================
    // VALIDATION
    // ==========================================

    private void validateLocation(

            double lat,

            double lng

    ) {

        if (!Double.isFinite(lat)

                || !Double.isFinite(lng)

                || Math.abs(lat) > 90

                || Math.abs(lng) > 180) {

            throw badRequest(
                    "Invalid delivery coordinates"
            );
        }
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
    }


    // ==========================================
    // DTOs
    // ==========================================

    public record RequestedItem(

            UUID menuItemId,

            int quantity

    ) {}


    public record SelectedItem(

            UUID menuItemId,

            String foodKey,

            String name,

            int quantity,

            BigDecimal unitPrice,

            BigDecimal subtotal

    ) {}


    // ==========================================
    // BACKWARD COMPATIBLE CHECKOUT QUOTE
    // ==========================================

    public record RestaurantQuote(

            UUID restaurantId,

            String restaurantName,

            double pickupLat,

            double pickupLng,

            boolean autoManaged,

            BigDecimal total,

            int preparationSeconds,

            double distanceKm,

            int activeOrders,

            double score,

            List<SelectedItem> items,

            PickupPlan pickupPlan

    ) {

        // Existing single-restaurant constructor.

        public RestaurantQuote(

                UUID restaurantId,

                String restaurantName,

                double pickupLat,

                double pickupLng,

                boolean autoManaged,

                BigDecimal total,

                int preparationSeconds,

                double distanceKm,

                int activeOrders,

                double score,

                List<SelectedItem> items

        ) {

            this(

                    restaurantId,

                    restaurantName,

                    pickupLat,

                    pickupLng,

                    autoManaged,

                    total,

                    preparationSeconds,

                    distanceKm,

                    activeOrders,

                    score,

                    items,

                    null
            );
        }


        public boolean isMultiRestaurant() {

            return pickupPlan != null

                    && pickupPlan.multiRestaurant();
        }
    }
}