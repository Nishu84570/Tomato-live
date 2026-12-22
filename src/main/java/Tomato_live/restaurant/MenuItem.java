package Tomato_live.restaurant;

import java.math.BigDecimal;
import java.util.UUID;

public record MenuItem(

        UUID id,

        UUID restaurantId,

        String foodKey,

        String name,

        String description,

        String category,

        BigDecimal price,

        int preparationSeconds,

        boolean vegetarian,

        boolean available,

        String imageUrl

) {
}