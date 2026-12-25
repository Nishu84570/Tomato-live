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
public class MultiRestaurantPlanner {

    private static final int MAX_ITEMS = 50;

    private static final int MAX_QUANTITY = 50;

    private static final double MAX_DISTANCE_KM = 10.0;

    private static final double ROAD_DISTANCE_FACTOR = 1.25;

    private static final double AVERAGE_SPEED_KMH = 22.0;

    private static final BigDecimal MAX_TOTAL =
            new BigDecimal("9999999999.99");

    private final MenuCatalogRepository menuRepository;

    public MultiRestaurantPlanner(
            MenuCatalogRepository menuRepository
    ) {

        this.menuRepository = menuRepository;
    }


    // ==========================================
    // CREATE SMART PICKUP PLAN
    // ==========================================

    @Transactional(readOnly = true)
    public PickupPlan plan(

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems,

            double deliveryLat,

            double deliveryLng

    ) {

        validateLocation(
                deliveryLat,
                deliveryLng
        );

        RequestedCart cart =
                loadCart(requestedItems);

        Map<UUID, List<
                MenuCatalogRepository.RestaurantCandidate
                >> restaurants =

                loadAvailableCandidates(

                        cart.quantities().keySet(),

                        deliveryLat,

                        deliveryLng
                );

        Set<String> remaining =
                new TreeSet<>(
                        cart.quantities().keySet()
                );

        List<RestaurantDraft> selected =
                new ArrayList<>();

        while (!remaining.isEmpty()) {

            RestaurantDraft best = null;

            int bestCoverage = 0;

            double bestScore =
                    Double.POSITIVE_INFINITY;

            for (var entry : restaurants.entrySet()) {

                List<MenuCatalogRepository.RestaurantCandidate>
                        matching = entry.getValue()

                        .stream()

                        .filter(candidate ->

                                remaining.contains(

                                        candidate.menuItem()
                                                .foodKey()
                                )
                        )

                        .toList();

                if (matching.isEmpty()) {

                    continue;
                }

                RestaurantDraft candidate =
                        buildDraft(

                                matching,

                                cart.quantities()
                        );

                int coverage =
                        candidate.items().size();

                double score =
                        calculateScore(

                                candidate,

                                deliveryLat,

                                deliveryLng
                        );

                boolean better =

                        coverage > bestCoverage

                        || (
                            coverage == bestCoverage
                            && score < bestScore
                        )

                        || (
                            coverage == bestCoverage
                            && Double.compare(
                                    score,
                                    bestScore
                            ) == 0

                            && best != null

                            && candidate.restaurantId()
                                    .compareTo(
                                            best.restaurantId()
                                    ) < 0
                        );

                if (better) {

                    best = candidate;

                    bestCoverage = coverage;

                    bestScore = score;
                }
            }

            if (best == null) {

                throw conflict(
                        "Some food items are currently unavailable"
                );
            }

            selected.add(best);

            for (PickupPlan.Item item : best.items()) {

                remaining.remove(
                        item.foodKey()
                );
            }

            restaurants.remove(
                    best.restaurantId()
            );
        }

        return buildPlan(

                selected,

                deliveryLat,

                deliveryLng
        );
    }


    // ==========================================
    // CONFIRM EXACT SELECTED ITEMS
    //
    // Never trust browser prices.
    // Revalidate availability and total.
    // ==========================================

    @Transactional(readOnly = true)
    public PickupPlan confirm(

            UUID expectedFirstRestaurant,

            List<RestaurantSelectionService.RequestedItem>
                    selectedItems,

            double deliveryLat,

            double deliveryLng,

            BigDecimal expectedTotal

    ) {

        validateLocation(
                deliveryLat,
                deliveryLng
        );

        if (expectedFirstRestaurant == null

                || expectedTotal == null

                || expectedTotal.signum() <= 0) {

            throw badRequest(
                    "A valid checkout quote is required"
            );
        }

        RequestedCart cart =
                loadCart(selectedItems);

        Map<UUID, List<
                MenuCatalogRepository.RestaurantCandidate
                >> available =

                loadAvailableCandidates(

                        cart.quantities().keySet(),

                        deliveryLat,

                        deliveryLng
                );

        Map<UUID, MenuCatalogRepository.RestaurantCandidate>
                availableItems = available.values()

                .stream()

                .flatMap(List::stream)

                .collect(

                        Collectors.toMap(

                                candidate ->
                                        candidate.menuItem().id(),

                                Function.identity()
                        )
                );

        Map<UUID, List<
                MenuCatalogRepository.RestaurantCandidate
                >> confirmed = new TreeMap<>();

        Set<String> includedFoodKeys =
                new HashSet<>();

        for (UUID itemId : cart.originalItems().keySet()) {

            var candidate =
                    availableItems.get(itemId);

            if (candidate == null) {

                throw conflict(

                        "Restaurant availability has changed. "

                        + "Please refresh your checkout quote."
                );
            }

            String foodKey =
                    candidate.menuItem().foodKey();

            if (!includedFoodKeys.add(foodKey)) {

                throw badRequest(

                        "Checkout quote contains duplicate dish allocations"
                );
            }

            confirmed.computeIfAbsent(

                    candidate.menuItem().restaurantId(),

                    ignored -> new ArrayList<>()

            ).add(candidate);
        }

        List<RestaurantDraft> drafts =
                confirmed.values()

                        .stream()

                        .map(candidates ->

                                buildDraft(

                                        candidates,

                                        cart.quantities()
                                )
                        )

                        .toList();

        PickupPlan plan = buildPlan(

                drafts,

                deliveryLat,

                deliveryLng
        );

        if (!plan.firstStop()

                .restaurantId()

                .equals(expectedFirstRestaurant)) {

            throw conflict(

                    "Pickup route has changed. "

                    + "Please request a new quote."
            );
        }

        if (plan.total()

                .compareTo(expectedTotal) != 0) {

            throw conflict(

                    "Food prices have changed. "

                    + "Please request a new quote."
            );
        }

        return plan;
    }


    // ==========================================
    // LOAD AND VALIDATE CUSTOMER CART
    // ==========================================

    private RequestedCart loadCart(

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems

    ) {

        if (requestedItems == null

                || requestedItems.isEmpty()

                || requestedItems.size() > MAX_ITEMS) {

            throw badRequest(
                    "Provide between 1 and 50 food items"
            );
        }

        Set<UUID> itemIds =
                new HashSet<>();

        for (var item : requestedItems) {

            if (item == null

                    || item.menuItemId() == null

                    || item.quantity() < 1

                    || item.quantity() > MAX_QUANTITY) {

                throw badRequest(
                        "Invalid food item or quantity"
                );
            }

            itemIds.add(
                    item.menuItemId()
            );
        }

        Map<UUID, MenuItem> originalItems =

                menuRepository.findByIds(itemIds)

                        .stream()

                        .collect(

                                Collectors.toMap(

                                        MenuItem::id,

                                        Function.identity()
                                )
                        );

        if (originalItems.size() != itemIds.size()) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "One or more food items do not exist"
            );
        }

        Map<String, Integer> quantities =
                new TreeMap<>();

        for (var request : requestedItems) {

            MenuItem item =
                    originalItems.get(

                            request.menuItemId()
                    );

            int quantity = quantities.merge(

                    item.foodKey(),

                    request.quantity(),

                    Integer::sum
            );

            if (quantity > MAX_QUANTITY) {

                throw badRequest(

                        "Maximum quantity per dish is 50"
                );
            }
        }

        return new RequestedCart(

                originalItems,

                quantities
        );
    }


    // ==========================================
    // FIND AVAILABLE RESTAURANTS
    // ==========================================

    private Map<UUID, List<
            MenuCatalogRepository.RestaurantCandidate
            >> loadAvailableCandidates(

            Set<String> foodKeys,

            double deliveryLat,

            double deliveryLng

    ) {

        Map<UUID, List<
                MenuCatalogRepository.RestaurantCandidate
                >> result = new TreeMap<>();

        for (var candidate :

                menuRepository.findRestaurantCandidates(
                        foodKeys
                )) {

            if (!candidate.menuItem().available()) {

                continue;
            }

            if (!validLocation(

                    candidate.lat(),

                    candidate.lng()

            )) {

                continue;
            }

            double distance = distanceKm(

                    candidate.lat(),

                    candidate.lng(),

                    deliveryLat,

                    deliveryLng
            );

            if (distance > MAX_DISTANCE_KM) {

                continue;
            }

            result.computeIfAbsent(

                    candidate.menuItem().restaurantId(),

                    ignored -> new ArrayList<>()

            ).add(candidate);
        }

        return result;
    }


    // ==========================================
    // PREPARE INDIVIDUAL RESTAURANT GROUP
    // ==========================================

    private RestaurantDraft buildDraft(

            List<MenuCatalogRepository.RestaurantCandidate>
                    candidates,

            Map<String, Integer> quantities

    ) {

        var first = candidates.getFirst();

        List<PickupPlan.Item> items =
                new ArrayList<>();

        int preparationSeconds =
                first.defaultPreparationSeconds();

        Set<String> included =
                new HashSet<>();

        for (var candidate : candidates) {

            MenuItem menu =
                    candidate.menuItem();

            if (!included.add(menu.foodKey())) {

                continue;
            }

            Integer quantity =
                    quantities.get(menu.foodKey());

            if (quantity == null) {

                continue;
            }

            BigDecimal subtotal =

                    menu.price().multiply(

                            BigDecimal.valueOf(quantity)
                    );

            items.add(

                    new PickupPlan.Item(

                            menu.id(),

                            menu.foodKey(),

                            menu.name(),

                            quantity,

                            menu.price(),

                            subtotal
                    )
            );

            preparationSeconds = Math.max(

                    preparationSeconds,

                    menu.preparationSeconds()
            );
        }

        long workloadDelay =

                Math.min(

                        Math.max(
                                0L,
                                first.activeOrders()
                        ) * 30L,

                        900L
                );

        int finalPreparation =

                (int) Math.min(

                        8100L,

                        Math.max(

                                5L,

                                preparationSeconds
                                        + workloadDelay
                        )
                );

        items.sort(

                Comparator.comparing(
                        PickupPlan.Item::foodKey
                )
        );

        return new RestaurantDraft(

                first.menuItem().restaurantId(),

                first.restaurantName(),

                first.lat(),

                first.lng(),

                finalPreparation,

                first.autoManaged(),

                List.copyOf(items)
        );
    }


    // ==========================================
    // RESTAURANT SCORING
    // ==========================================

    private double calculateScore(

            RestaurantDraft restaurant,

            double deliveryLat,

            double deliveryLng

    ) {

        double distance = distanceKm(

                restaurant.lat(),

                restaurant.lng(),

                deliveryLat,

                deliveryLng
        );

        double travelSeconds =

                distance

                        * ROAD_DISTANCE_FACTOR

                        / AVERAGE_SPEED_KMH

                        * 3600;

        double subtotal = restaurant.items()

                .stream()

                .map(PickupPlan.Item::subtotal)

                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add
                )

                .doubleValue();

        return restaurant.preparationSeconds()

                + travelSeconds

                + subtotal * 1.2;
    }


    // ==========================================
    // OPTIMIZE PICKUP SEQUENCE
    //
    // Build backwards from customer destination,
    // then reverse to produce pickup order.
    // ==========================================

    private PickupPlan buildPlan(

            List<RestaurantDraft> restaurants,

            double deliveryLat,

            double deliveryLng

    ) {

        if (restaurants.isEmpty()) {

            throw conflict(
                    "No available restaurant can fulfill the order"
            );
        }

        List<RestaurantDraft> remaining =
                new ArrayList<>(restaurants);

        List<RestaurantDraft> reversedRoute =
                new ArrayList<>();

        double currentLat = deliveryLat;

        double currentLng = deliveryLng;

        while (!remaining.isEmpty()) {

            final double fromLat = currentLat;

            final double fromLng = currentLng;

            RestaurantDraft next =

                    remaining.stream()

                            .min(

                                    Comparator

                                            .comparingDouble(

                                                    (RestaurantDraft restaurant) ->

                                                            distanceKm(

                                                                    fromLat,

                                                                    fromLng,

                                                                    restaurant.lat(),

                                                                    restaurant.lng()
                                                            )
                                            )

                                            .thenComparing(
                                                    RestaurantDraft::restaurantId
                                            )
                            )

                            .orElseThrow();

            reversedRoute.add(next);

            remaining.remove(next);

            currentLat = next.lat();

            currentLng = next.lng();
        }

        Collections.reverse(reversedRoute);

        List<PickupPlan.Stop> stops =
                new ArrayList<>();

        BigDecimal total =
                BigDecimal.ZERO;

        int preparationSeconds = 5;

        double plannedDistance = 0;

        for (int i = 0; i < reversedRoute.size(); i++) {

            RestaurantDraft restaurant =
                    reversedRoute.get(i);

            PickupPlan.Stop stop =

                    new PickupPlan.Stop(

                            i + 1,

                            restaurant.restaurantId(),

                            restaurant.restaurantName(),

                            restaurant.lat(),

                            restaurant.lng(),

                            restaurant.preparationSeconds(),

                            restaurant.autoManaged(),

                            restaurant.items()
                    );

            stops.add(stop);

            total = total.add(
                    stop.total()
            );

            preparationSeconds = Math.max(

                    preparationSeconds,

                    stop.preparationSeconds()
            );

            if (i > 0) {

                var previous =
                        reversedRoute.get(i - 1);

                plannedDistance += distanceKm(

                        previous.lat(),

                        previous.lng(),

                        restaurant.lat(),

                        restaurant.lng()
                );
            }
        }

        var last = reversedRoute.getLast();

        plannedDistance += distanceKm(

                last.lat(),

                last.lng(),

                deliveryLat,

                deliveryLng
        );

        plannedDistance *= ROAD_DISTANCE_FACTOR;

        if (total.signum() <= 0

                || total.compareTo(MAX_TOTAL) > 0) {

            throw badRequest(
                    "Order total exceeds supported limits"
            );
        }

        return new PickupPlan(

                stops,

                total,

                preparationSeconds,

                Math.round(
                        plannedDistance * 100.0
                ) / 100.0
        );
    }


    // ==========================================
    // HAVERSINE DISTANCE
    // ==========================================

    public static double distanceKm(

            double lat1,

            double lng1,

            double lat2,

            double lng2

    ) {

        double deltaLat =
                Math.toRadians(lat2 - lat1);

        double deltaLng =
                Math.toRadians(lng2 - lng1);

        double a =

                Math.pow(
                        Math.sin(deltaLat / 2),
                        2
                )

                + Math.cos(Math.toRadians(lat1))

                * Math.cos(Math.toRadians(lat2))

                * Math.pow(
                        Math.sin(deltaLng / 2),
                        2
                );

        a = Math.max(
                0,
                Math.min(1, a)
        );

        return 6371.0

                * 2

                * Math.atan2(

                        Math.sqrt(a),

                        Math.sqrt(1 - a)
                );
    }


    private void validateLocation(

            double lat,

            double lng

    ) {

        if (!validLocation(lat, lng)) {

            throw badRequest(
                    "Invalid delivery coordinates"
            );
        }
    }


    private boolean validLocation(

            double lat,

            double lng

    ) {

        return Double.isFinite(lat)

                && Double.isFinite(lng)

                && Math.abs(lat) <= 90

                && Math.abs(lng) <= 180;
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


    private record RequestedCart(

            Map<UUID, MenuItem> originalItems,

            Map<String, Integer> quantities

    ) {}


    private record RestaurantDraft(

            UUID restaurantId,

            String restaurantName,

            double lat,

            double lng,

            int preparationSeconds,

            boolean autoManaged,

            List<PickupPlan.Item> items

    ) {}
}