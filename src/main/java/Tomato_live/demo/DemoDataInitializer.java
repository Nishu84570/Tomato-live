package Tomato_live.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(DemoDataInitializer.class);

    private final DemoProperties properties;
    private final DemoActorRepository actorRepository;
    private final DemoRestaurantSeeder restaurantSeeder;
    private final DemoRiderSeeder riderSeeder;

    public DemoDataInitializer(
            DemoProperties properties,
            DemoActorRepository actorRepository,
            DemoRestaurantSeeder restaurantSeeder,
            DemoRiderSeeder riderSeeder
    ) {
        this.properties = properties;
        this.actorRepository = actorRepository;
        this.restaurantSeeder = restaurantSeeder;
        this.riderSeeder = riderSeeder;
    }

    @Override
    public void run(ApplicationArguments args) {

        if (!properties.isEnabled()) {

            log.info("Demo data provisioning disabled");

            return;
        }

        if (!actorRepository.isIntegrationReady()) {

            throw new IllegalStateException(
                    "Demo provisioning gateway is unavailable"
            );
        }

        log.info(
                "Initializing Tomato Live demo city: {}",
                properties.getCity()
        );

        var restaurantResult =
                restaurantSeeder.seedRestaurants();

        int riderCount = riderSeeder.seedRiders();

        if (restaurantResult.restaurants() == 0
                || restaurantResult.menuItems() == 0) {

            throw new IllegalStateException(
                    "Demo catalogue was not provisioned"
            );
        }

        log.info(
                """
                Tomato Live demo city initialized:
                City: {}
                Restaurants: {}
                Menu items: {}
                Riders: {}
                """,
                properties.getCity(),
                restaurantResult.restaurants(),
                restaurantResult.menuItems(),
                riderCount
        );
    }
}