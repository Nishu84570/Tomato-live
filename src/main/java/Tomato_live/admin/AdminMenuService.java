package Tomato_live.admin;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AdminMenuService {

    private final JdbcTemplate jdbc;

    private final AdminImageService imageService;


    public AdminMenuService(

            JdbcTemplate jdbc,

            AdminImageService imageService

    ) {

        this.jdbc = jdbc;

        this.imageService = imageService;
    }


    // ==========================================
    // ADMIN FOOD LIST
    // ==========================================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listFood() {

        return jdbc.queryForList(

                """
                SELECT

                    m.id,

                    m.restaurant_id,

                    u.name AS restaurant_name,

                    m.food_key,

                    m.name,

                    m.description,

                    m.category,

                    m.price,

                    m.preparation_seconds,

                    m.vegetarian,

                    m.available,

                    (
                        m.image_url IS NOT NULL

                        AND m.image_url <> ''
                    ) AS has_image,

                    r.admin_removed
                        AS restaurant_removed

                FROM menu_items m

                JOIN users u

                    ON u.id = m.restaurant_id

                JOIN restaurant_profiles r

                    ON r.user_id = m.restaurant_id

                WHERE u.role = 'RESTAURANT'

                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                ORDER BY

                    u.name,

                    m.name
                """
        );
    }


    // ==========================================
    // CREATE MENU ITEM
    // ==========================================

    @Transactional
    public Map<String, Object> addFood(

            UUID restaurantId,

            String foodKey,

            String name,

            String description,

            String category,

            BigDecimal price,

            int preparationSeconds,

            boolean vegetarian,

            String image

    ) {

        String cleanName =
                name.strip();

        String cleanCategory =
                category.strip();


        if (
                cleanName.isBlank()
                || cleanName.length() > 150
                || cleanCategory.isBlank()
                || cleanCategory.length() > 80
        ) {

            throw badRequest(
                    "Invalid food name or category"
            );
        }


        if (
                price == null
                || price.signum() <= 0
                || price.scale() > 2
                || price.compareTo(
                        new BigDecimal("9999999999.99")
                ) > 0
        ) {

            throw badRequest(
                    "Invalid food price"
            );
        }


        if (
                preparationSeconds < 5
                || preparationSeconds > 7200
        ) {

            throw badRequest(
                    "Invalid preparation duration"
            );
        }


        String normalizedKey =
                normalizeFoodKey(
                        foodKey,
                        cleanName
                );

        String imageUrl =
                imageService.validateImage(image);


        // Lock restaurant while adding menu item.
        // Prevent concurrent removal.

        List<UUID> restaurants =
                jdbc.query(

                        """
                        SELECT r.user_id

                        FROM restaurant_profiles r

                        JOIN users u

                            ON u.id = r.user_id

                        WHERE r.user_id = ?

                          AND r.admin_removed = FALSE

                          AND r.accepting_orders = TRUE

                          AND u.enabled = TRUE

                          AND u.role = 'RESTAURANT'

                          AND u.email LIKE
                              'demo-restaurant-%@tomato.invalid'

                        FOR SHARE OF r
                        """,

                        (rs, rowNum) ->
                                rs.getObject(
                                        "user_id",
                                        UUID.class
                                ),

                        restaurantId
                );


        if (restaurants.isEmpty()) {

            throw conflict(
                    "Restaurant is not available"
            );
        }


        UUID itemId = UUID.randomUUID();


        try {

            jdbc.update(

                    """
                    INSERT INTO menu_items (

                        id,

                        restaurant_id,

                        food_key,

                        name,

                        description,

                        category,

                        price,

                        preparation_seconds,

                        vegetarian,

                        available,

                        image_url,

                        created_at,

                        updated_at

                    )

                    VALUES (

                        ?, ?, ?, ?, ?, ?, ?, ?, ?,

                        TRUE,

                        ?,

                        CURRENT_TIMESTAMP,

                        CURRENT_TIMESTAMP
                    )
                    """,

                    itemId,

                    restaurantId,

                    normalizedKey,

                    cleanName,

                    description == null
                            ? ""
                            : description.strip(),

                    cleanCategory,

                    price,

                    preparationSeconds,

                    vegetarian,

                    imageUrl
            );

        } catch (DataIntegrityViolationException exception) {

            throw conflict(

                    "A food item with this key "

                    + "already exists at the restaurant."
            );
        }


        return Map.of(

                "id", itemId,

                "restaurantId", restaurantId,

                "foodKey", normalizedKey,

                "name", cleanName,

                "available", true
        );
    }


    // ==========================================
    // REMOVE FOOD FROM CATALOGUE
    // ==========================================

    @Transactional
    public void removeFood(UUID itemId) {

        updateAvailability(itemId, false);
    }


    // ==========================================
    // RESTORE FOOD
    // ==========================================

    @Transactional
    public void restoreFood(UUID itemId) {

        updateAvailability(itemId, true);
    }


    private void updateAvailability(

            UUID itemId,

            boolean available

    ) {

        int updated = jdbc.update(

                """
                UPDATE menu_items m

                SET available = ?,

                    updated_at = CURRENT_TIMESTAMP

                WHERE m.id = ?

                  AND EXISTS (

                      SELECT 1

                      FROM users u

                      JOIN restaurant_profiles r

                          ON r.user_id = u.id

                      WHERE u.id = m.restaurant_id

                        AND u.role = 'RESTAURANT'

                        AND u.email LIKE
                            'demo-restaurant-%@tomato.invalid'

                        AND (
                            ? = FALSE

                            OR (
                                r.admin_removed = FALSE

                                AND r.accepting_orders = TRUE
                            )
                        )
                  )
                """,

                available,

                itemId,

                available
        );


        if (updated != 1) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Food item or its restaurant is unavailable"
            );
        }
    }


    // ==========================================
    // NORMALIZE FOOD KEY
    // ==========================================

    private String normalizeFoodKey(

            String foodKey,

            String name

    ) {

        String value =

                foodKey == null || foodKey.isBlank()

                        ? name

                        : foodKey;


        String normalized = value

                .strip()

                .toLowerCase(Locale.ROOT)

                .replaceAll(
                        "[^a-z0-9]+",
                        "-"
                )

                .replaceAll(
                        "^-+|-+$",
                        ""
                );


        if (
                normalized.isBlank()
                || normalized.length() > 100
        ) {

            throw badRequest(
                    "Invalid food key"
            );
        }

        return normalized;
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