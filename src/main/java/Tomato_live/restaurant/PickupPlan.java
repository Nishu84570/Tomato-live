package Tomato_live.restaurant;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record PickupPlan(

        List<Stop> stops,

        BigDecimal total,

        int preparationSeconds,

        double plannedDistanceKm

) {

    public PickupPlan {

        stops = List.copyOf(stops);

        Objects.requireNonNull(total);

        if (stops.isEmpty()) {

            throw new IllegalArgumentException(
                    "Pickup plan requires at least one restaurant"
            );
        }
    }

    public Stop firstStop() {

        return stops.getFirst();
    }

    public boolean multiRestaurant() {

        return stops.size() > 1;
    }

    public boolean autoManaged() {

        return stops.stream()
                .allMatch(Stop::autoManaged);
    }

    public List<Item> items() {

        return stops.stream()
                .flatMap(stop -> stop.items().stream())
                .toList();
    }

    public record Stop(

            int stopNo,

            UUID restaurantId,

            String restaurantName,

            double pickupLat,

            double pickupLng,

            int preparationSeconds,

            boolean autoManaged,

            List<Item> items

    ) {

        public Stop {

            items = List.copyOf(items);

            Objects.requireNonNull(restaurantId);
            Objects.requireNonNull(restaurantName);

            if (items.isEmpty()) {

                throw new IllegalArgumentException(
                        "Restaurant pickup requires food items"
                );
            }
        }

        public BigDecimal total() {

            return items.stream()

                    .map(Item::subtotal)

                    .reduce(
                            BigDecimal.ZERO,
                            BigDecimal::add
                    );
        }
    }

    public record Item(

            UUID menuItemId,

            String foodKey,

            String name,

            int quantity,

            BigDecimal unitPrice,

            BigDecimal subtotal

    ) {

        public Item {

            Objects.requireNonNull(menuItemId);
            Objects.requireNonNull(foodKey);
            Objects.requireNonNull(name);
            Objects.requireNonNull(unitPrice);
            Objects.requireNonNull(subtotal);
        }
    }
}