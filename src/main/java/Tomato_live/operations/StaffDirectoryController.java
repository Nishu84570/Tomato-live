package Tomato_live.operations;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;


@RestController
public class StaffDirectoryController {

    private final JdbcTemplate jdbcTemplate;

    public StaffDirectoryController(
            JdbcTemplate jdbcTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
    }


    // ==========================================
    // RESTAURANT DIRECTORY
    // ==========================================

    @GetMapping("/api/restaurants/directory")
    @PreAuthorize("hasRole('RESTAURANT')")
    @Transactional(readOnly = true)
    public ResponseEntity<List<DirectoryItem>> restaurants(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID userId =
                UUID.fromString(jwt.getSubject());

        requireActiveRestaurant(userId);

        List<DirectoryItem> restaurants =
                jdbcTemplate.query(
                        """
                        SELECT
                            u.id,
                            u.name,
                            u.profile_photo AS image,

                            r.accepting_orders AS available,

                            r.auto_managed,

                            (
                                SELECT COUNT(*)
                                FROM menu_items m
                                WHERE m.restaurant_id = u.id
                                AND m.available = TRUE
                            ) AS food_items,

                            (
                                SELECT COUNT(*)
                                FROM orders o
                                WHERE o.restaurant_id = u.id
                                AND o.status IN (
                                    'PLACED',
                                    'ACCEPTED',
                                    'READY'
                                )
                            ) AS active_orders

                        FROM users u

                        JOIN restaurant_profiles r
                            ON r.user_id = u.id

                        WHERE u.role = 'RESTAURANT'
                        AND u.enabled = TRUE
                        AND r.admin_removed = FALSE

                        AND u.email LIKE
                            'demo-restaurant-%@tomato.invalid'

                        ORDER BY LOWER(u.name), u.id
                        """,

                        (rs, rowNumber) ->
                                new DirectoryItem(

                                        rs.getObject(
                                                "id",
                                                UUID.class
                                        ),

                                        rs.getString("name"),

                                        rs.getString("image"),

                                        rs.getBoolean(
                                                "available"
                                        ),

                                        rs.getInt(
                                                "food_items"
                                        ),

                                        rs.getInt(
                                                "active_orders"
                                        ),

                                        rs.getBoolean(
                                                "auto_managed"
                                        ),

                                        null,

                                        null,

                                        null

                                )
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(restaurants);
    }


    // ==========================================
    // RIDER DIRECTORY
    // ==========================================

    @GetMapping("/api/rider-dashboard/directory")
    @PreAuthorize("hasRole('RIDER')")
    @Transactional(readOnly = true)
    public ResponseEntity<List<DirectoryItem>> riders(

            @AuthenticationPrincipal Jwt jwt

    ) {

        UUID userId =
                UUID.fromString(jwt.getSubject());

        requireActiveRider(userId);

        List<DirectoryItem> riders =
                jdbcTemplate.query(
                        """
                        SELECT
                            u.id,
                            u.name,
                            u.profile_photo AS image,

                            r.available,

                            r.capacity,

                            r.occupied_slots,

                            GREATEST(
                                r.capacity - r.occupied_slots,
                                0
                            ) AS free_slots

                        FROM users u

                        JOIN rider_profiles r
                            ON r.user_id = u.id

                        WHERE u.role = 'RIDER'
                        AND u.enabled = TRUE
                        AND r.admin_removed = FALSE

                        AND u.email LIKE
                            'demo-rider-%@tomato.invalid'

                        ORDER BY LOWER(u.name), u.id
                        """,

                        (rs, rowNumber) ->
                                new DirectoryItem(

                                        rs.getObject(
                                                "id",
                                                UUID.class
                                        ),

                                        rs.getString("name"),

                                        rs.getString("image"),

                                        rs.getBoolean(
                                                "available"
                                        ),

                                        null,

                                        null,

                                        null,

                                        rs.getInt(
                                                "capacity"
                                        ),

                                        rs.getInt(
                                                "occupied_slots"
                                        ),

                                        rs.getInt(
                                                "free_slots"
                                        )

                                )
                );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(riders);
    }


    // ==========================================
    // RESTAURANT AUTHORIZATION
    // ==========================================

    private void requireActiveRestaurant(
            UUID userId
    ) {

        Boolean active =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (

                            SELECT 1

                            FROM users u

                            JOIN restaurant_profiles r
                                ON r.user_id = u.id

                            WHERE u.id = ?
                            AND u.role = 'RESTAURANT'
                            AND u.enabled = TRUE
                            AND r.admin_removed = FALSE

                        )
                        """,

                        Boolean.class,

                        userId
                );

        if (!Boolean.TRUE.equals(active)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Restaurant account is unavailable."
            );
        }
    }


    // ==========================================
    // RIDER AUTHORIZATION
    // ==========================================

    private void requireActiveRider(
            UUID userId
    ) {

        Boolean active =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (

                            SELECT 1

                            FROM users u

                            JOIN rider_profiles r
                                ON r.user_id = u.id

                            WHERE u.id = ?
                            AND u.role = 'RIDER'
                            AND u.enabled = TRUE
                            AND r.admin_removed = FALSE

                        )
                        """,

                        Boolean.class,

                        userId
                );

        if (!Boolean.TRUE.equals(active)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Rider account is unavailable."
            );
        }
    }


    // ==========================================
    // SAFE DIRECTORY RESPONSE
    // ==========================================

    public record DirectoryItem(

            UUID id,

            String name,

            String image,

            boolean available,

            Integer foodItems,

            Integer activeOrders,

            Boolean autoManaged,

            Integer capacity,

            Integer occupiedSlots,

            Integer freeSlots

    ) {}
}