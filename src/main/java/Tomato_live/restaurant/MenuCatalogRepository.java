package Tomato_live.restaurant;

import org.springframework.jdbc.core.RowMapper;

import org.springframework.jdbc.core.namedparam
        .MapSqlParameterSource;

import org.springframework.jdbc.core.namedparam
        .NamedParameterJdbcTemplate;

import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MenuCatalogRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public MenuCatalogRepository(
            NamedParameterJdbcTemplate jdbc
    ) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<MenuItem> MENU_MAPPER =
            (rs, rowNum) -> mapMenuItem(rs);

    private static MenuItem mapMenuItem(
            ResultSet rs
    ) throws SQLException {

        return new MenuItem(

                rs.getObject("id", UUID.class),

                rs.getObject(
                        "restaurant_id",
                        UUID.class
                ),

                rs.getString("food_key"),

                rs.getString("name"),

                rs.getString("description"),

                rs.getString("category"),

                rs.getBigDecimal("price"),

                rs.getInt("preparation_seconds"),

                rs.getBoolean("vegetarian"),

                rs.getBoolean("available"),

                rs.getString("image_url")
        );
    }

    public Optional<MenuItem> findById(UUID id) {

        String sql = """
                SELECT *
                FROM menu_items
                WHERE id = :id
                """;

        return jdbc.query(

                sql,

                new MapSqlParameterSource("id", id),

                MENU_MAPPER

        ).stream().findFirst();
    }

    public List<MenuItem> findByIds(
            Collection<UUID> ids
    ) {

        if (ids.isEmpty()) {
            return List.of();
        }

        String sql = """
                SELECT *
                FROM menu_items
                WHERE id IN (:ids)
                """;

        return jdbc.query(

                sql,

                new MapSqlParameterSource("ids", ids),

                MENU_MAPPER
        );
    }

    public List<MenuItem> findAvailableByRestaurant(
            UUID restaurantId
    ) {

        String sql = """
                SELECT *
                FROM menu_items
                WHERE restaurant_id = :restaurantId
                  AND available = TRUE
                ORDER BY category, name
                """;

        return jdbc.query(

                sql,

                new MapSqlParameterSource(
                        "restaurantId",
                        restaurantId
                ),

                MENU_MAPPER
        );
    }

    public List<RestaurantCandidate>
    findRestaurantCandidates(
            Collection<String> foodKeys
    ) {

        if (foodKeys.isEmpty()) {
            return List.of();
        }

        String sql = """
                SELECT
                    m.*,
                    u.name AS restaurant_name,
                    r.lat AS restaurant_lat,
                    r.lng AS restaurant_lng,
                    r.default_prep_seconds,
                    r.auto_managed,

                    (
                        SELECT COUNT(*)
                        FROM orders o
                        WHERE o.restaurant_id = r.user_id
                          AND o.status = 'ACCEPTED'
                    ) AS active_orders

                FROM menu_items m

                JOIN restaurant_profiles r
                    ON r.user_id = m.restaurant_id

                JOIN users u
                    ON u.id = r.user_id

                WHERE m.food_key IN (:foodKeys)
                  AND m.available = TRUE
                  AND r.accepting_orders = TRUE
                  AND u.enabled = TRUE
                  AND u.role = 'RESTAURANT'
                """;

        return jdbc.query(

                sql,

                new MapSqlParameterSource(
                        "foodKeys",
                        foodKeys
                ),

                (rs, rowNum) ->
                        new RestaurantCandidate(

                                mapMenuItem(rs),

                                rs.getString(
                                        "restaurant_name"
                                ),

                                rs.getDouble(
                                        "restaurant_lat"
                                ),

                                rs.getDouble(
                                        "restaurant_lng"
                                ),

                                rs.getInt(
                                        "default_prep_seconds"
                                ),

                                rs.getBoolean(
                                        "auto_managed"
                                ),

                                rs.getInt(
                                        "active_orders"
                                )
                        )
        );
    }

    public record RestaurantCandidate(

            MenuItem menuItem,

            String restaurantName,

            double lat,

            double lng,

            int defaultPreparationSeconds,

            boolean autoManaged,

            int activeOrders

    ) {
    }
}