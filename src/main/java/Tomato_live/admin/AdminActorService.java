package Tomato_live.admin;

import Tomato_live.rider.RiderLocationService;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AdminActorService {

    private final JdbcTemplate jdbc;

    private final PasswordEncoder passwordEncoder;

    private final RiderLocationService locationService;


    public AdminActorService(

            JdbcTemplate jdbc,

            PasswordEncoder passwordEncoder,

            RiderLocationService locationService

    ) {

        this.jdbc = jdbc;

        this.passwordEncoder = passwordEncoder;

        this.locationService = locationService;
    }


    // ==========================================
    // RESTAURANT DIRECTORY
    // ==========================================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listRestaurants() {

        return jdbc.queryForList(

                """
                SELECT

                    u.id,

                    u.name,

                    u.email,

                    u.enabled,

                    r.lat,

                    r.lng,

                    r.accepting_orders,

                    r.auto_managed,

                    r.admin_removed,

                    r.default_prep_seconds,

                    (
                        SELECT COUNT(*)

                        FROM menu_items m

                        WHERE m.restaurant_id = u.id

                          AND m.available = TRUE

                    ) AS food_count,

                    (
                        SELECT COUNT(*)

                        FROM orders o

                        WHERE o.restaurant_id = u.id

                          AND o.status NOT IN (
                              'DELIVERED',
                              'CANCELLED'
                          )

                    ) AS active_orders

                FROM users u

                JOIN restaurant_profiles r

                    ON r.user_id = u.id

                WHERE u.role = 'RESTAURANT'

                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                ORDER BY
                    r.admin_removed,
                    u.name
                """
        );
    }


    // ==========================================
    // RIDER DIRECTORY
    // ==========================================

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listRiders() {

        List<Map<String, Object>> rows =
                jdbc.queryForList(

                        """
                        SELECT

                            u.id,

                            u.name,

                            u.email,

                            u.enabled,

                            r.capacity,

                            r.occupied_slots,

                            r.available,

                            r.admin_removed,

                            (
                                r.capacity - r.occupied_slots
                            ) AS free_slots,

                            COALESCE(
                                s.enabled,
                                FALSE
                            ) AS simulation_enabled,

                            s.current_lat,

                            s.current_lng

                        FROM users u

                        JOIN rider_profiles r

                            ON r.user_id = u.id

                        LEFT JOIN simulated_riders s

                            ON s.rider_id = u.id

                        WHERE u.role = 'RIDER'

                          AND u.email LIKE
                              'demo-rider-%@tomato.invalid'

                        ORDER BY
                            r.admin_removed,
                            u.name
                        """
                );


        List<Map<String, Object>> result =
                new ArrayList<>();


        for (Map<String, Object> row : rows) {

            Map<String, Object> rider =
                    new LinkedHashMap<>(row);

            UUID id = (UUID) row.get("id");

            Boolean online = null;


            if (
                    Boolean.TRUE.equals(
                            row.get("admin_removed")
                    )
                    || !Boolean.TRUE.equals(
                            row.get("enabled")
                    )
            ) {

                online = false;

            } else {

                try {

                    online =
                            locationService.isOnline(id);

                } catch (RuntimeException exception) {

                    // Unknown if the live location
                    // store is temporarily unavailable.

                    online = null;
                }
            }


            rider.put("online", online);

            result.add(rider);
        }

        return result;
    }


    // ==========================================
    // CREATE AUTOMATED RESTAURANT
    // ==========================================

    @Transactional
    public Map<String, Object> createRestaurant(

            String name,

            String password,

            double lat,

            double lng,

            int preparationSeconds

    ) {

        validateName(name);

        validatePassword(password);

        validateCoordinates(lat, lng);


        if (
                preparationSeconds < 5
                || preparationSeconds > 7200
        ) {

            throw badRequest(
                    "Invalid preparation duration"
            );
        }


        UUID id = UUID.randomUUID();

        String email =

                "demo-restaurant-managed-"

                + id

                + "@tomato.invalid";


        insertUser(

                id,

                name,

                email,

                password,

                "RESTAURANT"
        );


        jdbc.update(

                """
                INSERT INTO restaurant_profiles (

                    user_id,

                    lat,

                    lng,

                    default_prep_seconds,

                    accepting_orders,

                    auto_managed,

                    admin_removed

                )

                VALUES (
                    ?, ?, ?, ?, TRUE, TRUE, FALSE
                )
                """,

                id,

                lat,

                lng,

                preparationSeconds
        );


        return Map.of(

                "id", id,

                "name", name.strip(),

                "email", email,

                "role", "RESTAURANT",

                "autoManaged", true
        );
    }


    // ==========================================
    // CREATE AUTOMATED RIDER
    // ==========================================

    @Transactional
    public Map<String, Object> createRider(

            String name,

            String password,

            double lat,

            double lng,

            double speedKmh

    ) {

        validateName(name);

        validatePassword(password);

        validateCoordinates(lat, lng);


        if (
                !Double.isFinite(speedKmh)
                || speedKmh < 1
                || speedKmh > 100
        ) {

            throw badRequest(
                    "Invalid simulated rider speed"
            );
        }


        UUID id = UUID.randomUUID();

        String email =

                "demo-rider-managed-"

                + id

                + "@tomato.invalid";


        insertUser(

                id,

                name,

                email,

                password,

                "RIDER"
        );


        // Existing autonomous simulation processes
        // one active delivery at a time.

        jdbc.update(

                """
                INSERT INTO rider_profiles (

                    user_id,

                    capacity,

                    occupied_slots,

                    available,

                    admin_removed

                )

                VALUES (
                    ?, 1, 0, TRUE, FALSE
                )
                """,

                id
        );


        jdbc.update(

                """
                INSERT INTO simulated_riders (

                    rider_id,

                    enabled,

                    current_lat,

                    current_lng,

                    speed_kmh,

                    simulation_state

                )

                VALUES (

                    ?,

                    TRUE,

                    ?,

                    ?,

                    ?,

                    'IDLE'
                )
                """,

                id,

                lat,

                lng,

                speedKmh
        );


        return Map.of(

                "id", id,

                "name", name.strip(),

                "email", email,

                "role", "RIDER",

                "capacity", 1,

                "simulationConfigured", true
        );
    }


    // ==========================================
    // REMOVE RESTAURANT
    // ==========================================

    @Transactional
    public void removeRestaurant(UUID id) {

        lockRestaurant(id);


        Long activeOrders = jdbc.queryForObject(

                """
                SELECT COUNT(*)

                FROM orders

                WHERE restaurant_id = ?

                  AND status NOT IN (

                      'DELIVERED',

                      'CANCELLED'
                  )
                """,

                Long.class,

                id
        );


        if (
                activeOrders != null
                && activeOrders > 0
        ) {

            throw conflict(

                    "Restaurant has active orders. "

                    + "Wait until all orders are completed."
            );
        }


        jdbc.update(

                """
                UPDATE restaurant_profiles

                SET accepting_orders = FALSE,

                    admin_removed = TRUE

                WHERE user_id = ?
                """,

                id
        );
    }


    // ==========================================
    // RESTORE RESTAURANT
    // ==========================================

    @Transactional
    public void restoreRestaurant(UUID id) {

        lockRestaurant(id);


        jdbc.update(

                """
                UPDATE restaurant_profiles

                SET admin_removed = FALSE,

                    accepting_orders = TRUE

                WHERE user_id = ?
                """,

                id
        );
    }


    // ==========================================
    // REMOVE RIDER
    // ==========================================

    @Transactional
    public void removeRider(UUID id) {

        lockSimulation(id);

        int occupiedSlots =
                lockRider(id);


        if (occupiedSlots > 0) {

            throw conflict(

                    "Rider has reserved delivery slots. "

                    + "Wait until active assignments finish."
            );
        }


        Long activeOrders = jdbc.queryForObject(

                """
                SELECT COUNT(*)

                FROM orders

                WHERE rider_id = ?

                  AND status NOT IN (

                      'DELIVERED',

                      'CANCELLED'
                  )
                """,

                Long.class,

                id
        );


        Long pendingOffers = jdbc.queryForObject(

                """
                SELECT COUNT(*)

                FROM rider_offers

                WHERE rider_id = ?

                  AND status = 'PENDING'
                """,

                Long.class,

                id
        );


        if (
                (activeOrders != null && activeOrders > 0)

                || (pendingOffers != null && pendingOffers > 0)
        ) {

            throw conflict(
                    "Rider has active orders or pending offers"
            );
        }


        jdbc.update(

                """
                UPDATE rider_profiles

                SET available = FALSE,

                    admin_removed = TRUE

                WHERE user_id = ?
                """,

                id
        );


        jdbc.update(

                """
                UPDATE simulated_riders

                SET enabled = FALSE,

                    updated_at = clock_timestamp()

                WHERE rider_id = ?
                """,

                id
        );
    }


    // ==========================================
    // RESTORE RIDER
    // ==========================================

    @Transactional
    public void restoreRider(UUID id) {

        lockSimulation(id);

        lockRider(id);


        jdbc.update(

                """
                UPDATE rider_profiles

                SET admin_removed = FALSE,

                    available = TRUE

                WHERE user_id = ?
                """,

                id
        );


        jdbc.update(

                """
                UPDATE simulated_riders

                SET enabled = TRUE,

                    updated_at = clock_timestamp()

                WHERE rider_id = ?
                """,

                id
        );
    }


    // ==========================================
    // CREATE USER WITH HASHED PASSWORD
    // ==========================================

    private void insertUser(

            UUID id,

            String name,

            String email,

            String password,

            String role

    ) {

        try {

            jdbc.update(

                    """
                    INSERT INTO users (

                        id,

                        name,

                        email,

                        password,

                        role,

                        enabled,

                        created_at

                    )

                    VALUES (

                        ?, ?, ?, ?, ?,

                        TRUE,

                        CURRENT_TIMESTAMP
                    )
                    """,

                    id,

                    name.strip(),

                    email,

                    passwordEncoder.encode(password),

                    role
            );

        } catch (DataIntegrityViolationException exception) {

            throw conflict(
                    "Unable to create actor account"
            );
        }
    }


    // ==========================================
    // RESTAURANT ROW LOCK
    // ==========================================

    private void lockRestaurant(UUID id) {

        List<UUID> rows = jdbc.query(

                """
                SELECT r.user_id

                FROM restaurant_profiles r

                JOIN users u

                    ON u.id = r.user_id

                WHERE r.user_id = ?

                  AND u.role = 'RESTAURANT'

                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                FOR UPDATE OF r
                """,

                (rs, rowNum) ->
                        rs.getObject(
                                "user_id",
                                UUID.class
                        ),

                id
        );


        if (rows.isEmpty()) {

            throw notFound(
                    "Managed restaurant not found"
            );
        }
    }


    // ==========================================
    // LOCK SIMULATION BEFORE RIDER PROFILE
    // ==========================================

    private void lockSimulation(UUID id) {

        jdbc.query(

                """
                SELECT rider_id

                FROM simulated_riders

                WHERE rider_id = ?

                FOR UPDATE
                """,

                (rs, rowNum) ->
                        rs.getObject(
                                "rider_id",
                                UUID.class
                        ),

                id
        );
    }


    // ==========================================
    // RIDER ROW LOCK
    // ==========================================

    private int lockRider(UUID id) {

        List<Integer> rows = jdbc.query(

                """
                SELECT r.occupied_slots

                FROM rider_profiles r

                JOIN users u

                    ON u.id = r.user_id

                WHERE r.user_id = ?

                  AND u.role = 'RIDER'

                  AND u.email LIKE
                      'demo-rider-%@tomato.invalid'

                FOR UPDATE OF r
                """,

                (rs, rowNum) ->
                        rs.getInt("occupied_slots"),

                id
        );


        if (rows.isEmpty()) {

            throw notFound(
                    "Managed rider not found"
            );
        }

        return rows.getFirst();
    }


    // ==========================================
    // VALIDATION
    // ==========================================

    private void validateName(String name) {

        if (
                name == null
                || name.isBlank()
                || name.strip().length() > 100
                || name.codePoints().anyMatch(
                        Character::isISOControl
                )
        ) {

            throw badRequest(
                    "Invalid actor name"
            );
        }
    }


    private void validatePassword(String password) {

        if (
                password == null
                || password.length() < 12
                || password.getBytes(
                        StandardCharsets.UTF_8
                ).length > 72
        ) {

            throw badRequest(

                    "Password must contain at least "

                    + "12 characters and no more "

                    + "than 72 UTF-8 bytes."
            );
        }
    }


    private void validateCoordinates(

            double lat,

            double lng

    ) {

        if (

                !Double.isFinite(lat)

                || !Double.isFinite(lng)

                || lat < -90

                || lat > 90

                || lng < -180

                || lng > 180
        ) {

            throw badRequest(
                    "Invalid coordinates"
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


    private ResponseStatusException notFound(
            String message
    ) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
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