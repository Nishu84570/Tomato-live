package Tomato_live.demo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.UUID;

@Repository
public class DemoActorRepository {

    private final JdbcTemplate jdbc;

    private final ObjectProvider<DemoProvisioningGateway>
            gatewayProvider;


    public DemoActorRepository(

            JdbcTemplate jdbc,

            ObjectProvider<DemoProvisioningGateway>
                    gatewayProvider

    ) {

        this.jdbc = jdbc;

        this.gatewayProvider = gatewayProvider;
    }


    public boolean isIntegrationReady() {

        return gatewayProvider.getIfAvailable() != null;
    }


    // Serialize demo provisioning across application instances.

    public void acquireProvisioningLock() {

        jdbc.execute(
                "SELECT pg_advisory_xact_lock(731002031)"
        );
    }


    public UUID ensureRestaurant(
            RestaurantSpec restaurant
    ) {

        validateDemoEmail(
                restaurant.email(),
                "demo-restaurant-"
        );

        return requireGateway()
                .ensureRestaurant(restaurant);
    }


    public void ensureMenuItem(
            MenuItemSpec menuItem
    ) {

        requireGateway()
                .ensureMenuItem(menuItem);
    }


    public UUID ensureRider(
            RiderSpec rider
    ) {

        validateDemoEmail(
                rider.email(),
                "demo-rider-"
        );

        if (rider.capacity() != 1) {

            throw new IllegalArgumentException(
                    "Demo riders must have capacity one"
            );
        }

        return requireGateway()
                .ensureRider(rider);
    }


    private DemoProvisioningGateway requireGateway() {

        DemoProvisioningGateway gateway =

                gatewayProvider.getIfAvailable();

        if (gateway == null) {

            throw new IllegalStateException(
                    "Demo provisioning integration unavailable"
            );
        }

        return gateway;
    }


    private void validateDemoEmail(

            String email,

            String requiredPrefix

    ) {

        if (email == null

                || !email.startsWith(requiredPrefix)

                || !email.endsWith("@tomato.invalid")) {

            throw new IllegalArgumentException(
                    "Invalid demo actor identity"
            );
        }
    }


    public record RestaurantSpec(

            String key,

            String email,

            String name,

            String cuisine,

            String description,

            String city,

            double lat,

            double lng,

            int preparationSeconds,

            boolean autoManaged

    ) {
    }


    public record MenuItemSpec(

            UUID restaurantId,

            String key,

            String name,

            String description,

            String category,

            BigDecimal price,

            boolean vegetarian,

            boolean available

    ) {
    }


    public record RiderSpec(

            String key,

            String email,

            String name,

            double lat,

            double lng,

            int capacity

    ) {
    }


    // Implement using the existing actor and catalog services.
    // Every ensure operation must be idempotent.

    public interface DemoProvisioningGateway {

        UUID ensureRestaurant(
                RestaurantSpec restaurant
        );

        void ensureMenuItem(
                MenuItemSpec menuItem
        );

        UUID ensureRider(
                RiderSpec rider
        );
    }
}