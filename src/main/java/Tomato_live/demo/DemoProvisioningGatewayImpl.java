package Tomato_live.demo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DemoProvisioningGatewayImpl
        implements DemoActorRepository.DemoProvisioningGateway {

    private final JdbcTemplate jdbc;
    private final String internalPasswordHash;

    public DemoProvisioningGatewayImpl(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder
    ) {
        this.jdbc = jdbc;

        this.internalPasswordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
                        + UUID.randomUUID().toString()
        );
    }

    @Override
    public UUID ensureRestaurant(
            DemoActorRepository.RestaurantSpec restaurant
    ) {

        UUID userId = ensureUser(
                restaurant.email(),
                restaurant.name(),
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
                    auto_managed
                )
                VALUES (?, ?, ?, ?, TRUE, ?)

                ON CONFLICT (user_id)
                DO UPDATE SET
                    lat = EXCLUDED.lat,
                    lng = EXCLUDED.lng,
                    default_prep_seconds =
                        EXCLUDED.default_prep_seconds,
                    accepting_orders =
                        EXCLUDED.accepting_orders,
                    auto_managed =
                        EXCLUDED.auto_managed
                """,
                userId,
                restaurant.lat(),
                restaurant.lng(),
                restaurant.preparationSeconds(),
                restaurant.autoManaged()
        );

        return userId;
    }

    @Override
    public void ensureMenuItem(
            DemoActorRepository.MenuItemSpec item
    ) {

        int updated = jdbc.update(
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
                    available
                )

                SELECT
                    gen_random_uuid(),
                    r.user_id,
                    ?,
                    ?,
                    ?,
                    ?,
                    ?,
                    r.default_prep_seconds,
                    ?,
                    ?

                FROM restaurant_profiles r

                JOIN users u
                    ON u.id = r.user_id

                WHERE r.user_id = ?
                  AND u.role = 'RESTAURANT'
                  AND u.email LIKE
                      'demo-restaurant-%@tomato.invalid'

                ON CONFLICT (
                    restaurant_id,
                    food_key
                )

                DO UPDATE SET
                    name = EXCLUDED.name,
                    description = EXCLUDED.description,
                    category = EXCLUDED.category,
                    price = EXCLUDED.price,
                    preparation_seconds =
                        EXCLUDED.preparation_seconds,
                    vegetarian = EXCLUDED.vegetarian,
                    available = EXCLUDED.available,
                    updated_at = NOW()
                """,
                item.key(),
                item.name(),
                item.description(),
                item.category(),
                item.price(),
                item.vegetarian(),
                item.available(),
                item.restaurantId()
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Unable to provision menu item: "
                            + item.key()
            );
        }
    }

    @Override
    public UUID ensureRider(
            DemoActorRepository.RiderSpec rider
    ) {

        UUID userId = ensureUser(
                rider.email(),
                rider.name(),
                "RIDER"
        );

        jdbc.update(
                """
                INSERT INTO rider_profiles (
                    user_id,
                    capacity,
                    occupied_slots,
                    available
                )

                VALUES (?, ?, 0, TRUE)

                ON CONFLICT (user_id)
                DO NOTHING
                """,
                userId,
                rider.capacity()
        );

        Integer existingCapacity = jdbc.queryForObject(
                """
                SELECT capacity
                FROM rider_profiles
                WHERE user_id = ?
                """,
                Integer.class,
                userId
        );

        if (existingCapacity == null
                || existingCapacity != rider.capacity()) {

            throw new IllegalStateException(
                    "Invalid existing demo rider capacity"
            );
        }

        return userId;
    }

    private UUID ensureUser(
            String email,
            String name,
            String role
    ) {

        return jdbc.queryForObject(
                """
                INSERT INTO users (
                    id,
                    name,
                    email,
                    password,
                    role,
                    enabled
                )

                VALUES (?, ?, ?, ?, ?, TRUE)

                ON CONFLICT (email)

                DO UPDATE SET
                    name = EXCLUDED.name,
                    enabled = TRUE

                WHERE users.role = EXCLUDED.role

                RETURNING id
                """,
                UUID.class,
                UUID.randomUUID(),
                name,
                email,
                internalPasswordHash,
                role
        );
    }
}