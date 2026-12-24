package Tomato_live.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class DemoRestaurantSeeder {

    private static final Logger log =

            LoggerFactory.getLogger(
                    DemoRestaurantSeeder.class
            );


    private final DemoProperties properties;

    private final DemoRestaurantCatalog catalog;

    private final DemoActorRepository actorRepository;


    public DemoRestaurantSeeder(

            DemoProperties properties,

            DemoRestaurantCatalog catalog,

            DemoActorRepository actorRepository

    ) {

        this.properties = properties;

        this.catalog = catalog;

        this.actorRepository = actorRepository;
    }


    @Transactional
    public SeedResult seedRestaurants() {

        if (!properties.isEnabled()) {

            return new SeedResult(0, 0);
        }

        actorRepository.acquireProvisioningLock();

        int restaurantCount = 0;

        int menuItemCount = 0;


        for (var restaurant : catalog.getRestaurants()) {

            double lat = properties.getCenterLat()

                    + restaurant.latitudeOffset();


            double lng = properties.getCenterLng()

                    + restaurant.longitudeOffset();


            validateCoordinates(lat, lng);


            String email =

                    "demo-restaurant-"

                    + restaurant.key()

                    + "@tomato.invalid";


            UUID restaurantId =

                    actorRepository.ensureRestaurant(

                            new DemoActorRepository.RestaurantSpec(

                                    restaurant.key(),

                                    email,

                                    restaurant.name(),

                                    restaurant.cuisine(),

                                    restaurant.description(),

                                    properties.getCity(),

                                    lat,

                                    lng,

                                    restaurant.preparationSeconds(),

                                    true
                            )
                    );


            restaurantCount++;


            for (var item : restaurant.menuItems()) {

                actorRepository.ensureMenuItem(

                        new DemoActorRepository.MenuItemSpec(

                                restaurantId,

                                item.key(),

                                item.name(),

                                item.description(),

                                item.category(),

                                item.price(),

                                item.vegetarian(),

                                true
                        )
                );

                menuItemCount++;
            }


            log.info(

                    "Demo restaurant provisioned: {}",

                    restaurant.name()
            );
        }


        return new SeedResult(

                restaurantCount,

                menuItemCount
        );
    }


    private void validateCoordinates(

            double lat,

            double lng

    ) {

        if (!Double.isFinite(lat)

                || !Double.isFinite(lng)

                || Math.abs(lat) > 90

                || Math.abs(lng) > 180) {

            throw new IllegalArgumentException(
                    "Invalid demo restaurant coordinates"
            );
        }
    }


    public record SeedResult(

            int restaurants,

            int menuItems

    ) {
    }
}