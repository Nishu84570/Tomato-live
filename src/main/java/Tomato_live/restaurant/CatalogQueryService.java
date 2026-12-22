package Tomato_live.restaurant;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.namedparam
        .MapSqlParameterSource;

import org.springframework.jdbc.core.namedparam
        .NamedParameterJdbcTemplate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class CatalogQueryService {

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogQueryService(
            NamedParameterJdbcTemplate jdbc
    ) {
        this.jdbc = jdbc;
    }

    public List<CatalogItem> searchFood(

            String search,

            String category,

            UUID restaurantId,

            Boolean vegetarian,

            int limit,

            int offset

    ) {

        validatePagination(limit, offset);

        StringBuilder sql = new StringBuilder(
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

                    m.image_url

                FROM menu_items m

                JOIN restaurant_profiles r
                    ON r.user_id = m.restaurant_id

                JOIN users u
                    ON u.id = r.user_id

                WHERE m.available = TRUE

                  AND r.accepting_orders = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'
                """
        );

        MapSqlParameterSource parameters =
                new MapSqlParameterSource();

        if (search != null && !search.isBlank()) {

            if (search.length() > 100) {

                throw new ResponseStatusException(

                        HttpStatus.BAD_REQUEST,

                        "Search text is too long"
                );
            }

            sql.append(
                    """

                    AND (
                        m.name ILIKE :search
                        OR m.description ILIKE :search
                        OR m.category ILIKE :search
                    )
                    """
            );

            parameters.addValue(

                    "search",

                    "%" + search.strip() + "%"
            );
        }

        if (category != null && !category.isBlank()) {

            sql.append(
                    """

                    AND LOWER(m.category) = LOWER(:category)
                    """
            );

            parameters.addValue(
                    "category",
                    category.strip()
            );
        }

        if (restaurantId != null) {

            sql.append(
                    """

                    AND m.restaurant_id = :restaurantId
                    """
            );

            parameters.addValue(
                    "restaurantId",
                    restaurantId
            );
        }

        if (vegetarian != null) {

            sql.append(
                    """

                    AND m.vegetarian = :vegetarian
                    """
            );

            parameters.addValue(
                    "vegetarian",
                    vegetarian
            );
        }

        sql.append(
                """

                ORDER BY m.name, m.id

                LIMIT :limit

                OFFSET :offset
                """
        );

        parameters.addValue("limit", limit);

        parameters.addValue("offset", offset);

        return jdbc.query(

                sql.toString(),

                parameters,

                (rs, rowNum) -> new CatalogItem(

                        rs.getObject(
                                "id",
                                UUID.class
                        ),

                        rs.getObject(
                                "restaurant_id",
                                UUID.class
                        ),

                        rs.getString(
                                "restaurant_name"
                        ),

                        rs.getString("food_key"),

                        rs.getString("name"),

                        rs.getString("description"),

                        rs.getString("category"),

                        rs.getBigDecimal("price"),

                        rs.getInt(
                                "preparation_seconds"
                        ),

                        rs.getBoolean("vegetarian"),

                        rs.getString("image_url")
                )
        );
    }

    public List<RestaurantSummary> findRestaurants(

            int limit,

            int offset

    ) {

        validatePagination(limit, offset);

        String sql = """
                SELECT

                    u.id,

                    u.name,

                    r.lat,

                    r.lng,

                    r.default_prep_seconds,

                    r.auto_managed,

                    (
                        SELECT COUNT(*)

                        FROM menu_items m

                        WHERE m.restaurant_id = u.id

                          AND m.available = TRUE

                    ) AS available_items

                FROM users u

                JOIN restaurant_profiles r
                    ON r.user_id = u.id

                WHERE u.role = 'RESTAURANT'

                  AND u.enabled = TRUE

                  AND r.accepting_orders = TRUE

                ORDER BY u.name, u.id

                LIMIT :limit

                OFFSET :offset
                """;

        MapSqlParameterSource parameters =
                new MapSqlParameterSource()

                        .addValue("limit", limit)

                        .addValue("offset", offset);

        return jdbc.query(

                sql,

                parameters,

                (rs, rowNum) ->
                        new RestaurantSummary(

                                rs.getObject(
                                        "id",
                                        UUID.class
                                ),

                                rs.getString("name"),

                                rs.getDouble("lat"),

                                rs.getDouble("lng"),

                                rs.getInt(
                                        "default_prep_seconds"
                                ),

                                rs.getBoolean(
                                        "auto_managed"
                                ),

                                rs.getLong(
                                        "available_items"
                                )
                        )
        );
    }

    public List<String> findCategories() {

        String sql = """
                SELECT DISTINCT m.category

                FROM menu_items m

                JOIN restaurant_profiles r
                    ON r.user_id = m.restaurant_id

                JOIN users u
                    ON u.id = r.user_id

                WHERE m.available = TRUE

                  AND r.accepting_orders = TRUE

                  AND u.enabled = TRUE

                  AND u.role = 'RESTAURANT'

                ORDER BY m.category
                """;

        return jdbc.query(

                sql,

                new MapSqlParameterSource(),

                (rs, rowNum) ->
                        rs.getString("category")
        );
    }

    private void validatePagination(
            int limit,
            int offset
    ) {

        if (limit < 1
                || limit > 100
                || offset < 0
                || offset > 10000) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid pagination parameters"
            );
        }
    }

    public record CatalogItem(

            UUID id,

            UUID restaurantId,

            String restaurantName,

            String foodKey,

            String name,

            String description,

            String category,

            BigDecimal price,

            int preparationSeconds,

            boolean vegetarian,

            String imageUrl

    ) {
    }

    public record RestaurantSummary(

            UUID id,

            String name,

            double lat,

            double lng,

            int preparationSeconds,

            boolean autoManaged,

            long availableItems

    ) {
    }
}