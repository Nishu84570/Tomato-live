package Tomato_live.restaurant;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class CatalogCheckoutService {

    private final RestaurantSelectionService selectionService;

    private final JdbcTemplate jdbc;

    public CatalogCheckoutService(

            RestaurantSelectionService selectionService,

            JdbcTemplate jdbc
    ) {

        this.selectionService = selectionService;

        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public RestaurantSelectionService.RestaurantQuote
    createQuote(

            UUID preferredRestaurantId,

            List<RestaurantSelectionService.RequestedItem>
                    requestedItems,

            double deliveryLat,

            double deliveryLng

    ) {

        return selectionService.selectRestaurant(

                preferredRestaurantId,

                requestedItems,

                deliveryLat,

                deliveryLng
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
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

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Restaurant quote must be confirmed before checkout"
            );
        }

        if (expectedTotal == null
                || expectedTotal.signum() <= 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "A valid confirmed order total is required"
            );
        }

        RestaurantSelectionService.RestaurantQuote
                currentQuote =

                selectionService.selectRestaurant(

                        restaurantId,

                        requestedItems,

                        deliveryLat,

                        deliveryLng
                );

        if (currentQuote.total()
                .compareTo(expectedTotal) != 0) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Food prices have changed. Request a new quote"
            );
        }

        if (currentQuote.total().compareTo(

                new BigDecimal("9999999999.99")

        ) > 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Order total exceeds the supported limit"
            );
        }

        return currentQuote;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveOrderSnapshots(

            UUID orderId,

            RestaurantSelectionService.RestaurantQuote quote

    ) {

        Object[] orderInformation =

                jdbc.queryForObject(

                        """
                        SELECT restaurant_id, total, status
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
    }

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
}