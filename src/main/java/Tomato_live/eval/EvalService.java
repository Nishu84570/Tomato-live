package Tomato_live.eval;

import Tomato_live.customer.CustomerProfile;
import Tomato_live.customer.CustomerProfileRepository;

import Tomato_live.restaurant.RestaurantProfile;
import Tomato_live.restaurant.RestaurantProfileRepository;

import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;

import Tomato_live.security.JwtService;

import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;

import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class EvalService {

    public static final String RIDER_GEO_KEY =
            "tomato:riders:geo";

    public static final String RIDER_LAST_SEEN_KEY =
            "tomato:riders:last_seen";

    private final UserRepository userRepository;

    private final RiderProfileRepository riderRepository;

    private final RestaurantProfileRepository restaurantRepository;

    private final CustomerProfileRepository customerRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final StringRedisTemplate redisTemplate;

    public EvalService(
            UserRepository userRepository,
            RiderProfileRepository riderRepository,
            RestaurantProfileRepository restaurantRepository,
            CustomerProfileRepository customerRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            StringRedisTemplate redisTemplate
    ) {

        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.redisTemplate = redisTemplate;
    }

    @Transactional
    public ActorsResponse createActors(ActorsRequest request) {

        List<RiderActor> riders = new ArrayList<>();
        List<Actor> restaurants = new ArrayList<>();
        List<Actor> customers = new ArrayList<>();

        List<RiderProfile> riderProfiles = new ArrayList<>();
        List<RestaurantProfile> restaurantProfiles = new ArrayList<>();
        List<CustomerProfile> customerProfiles = new ArrayList<>();

        double lat = request.near().lat();
        double lng = request.near().lng();

        // Evaluation accounts authenticate through returned JWTs.
        // Generate a random password that is never returned.
        String passwordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
                        + UUID.randomUUID().toString()
        );

        // Create Riders
        for (int i = 0; i < request.riders(); i++) {

            User user = createUser(
                    "Eval Rider " + (i + 1),
                    Role.RIDER,
                    passwordHash
            );

            RiderProfile profile = new RiderProfile(
                    user.getId(),
                    request.riderCapacity()
            );

            riderProfiles.add(profile);

            riders.add(
                    new RiderActor(
                            user.getId(),
                            jwtService.generateToken(user),
                            profile.getCapacity()
                    )
            );
        }

        // Create Restaurants
        for (int i = 0; i < request.restaurants(); i++) {

            User user = createUser(
                    "Eval Restaurant " + (i + 1),
                    Role.RESTAURANT,
                    passwordHash
            );

            RestaurantProfile profile =
                    new RestaurantProfile(
                            user.getId(),
                            lat,
                            lng,
                            false
                    );

            restaurantProfiles.add(profile);

            restaurants.add(
                    new Actor(
                            user.getId(),
                            jwtService.generateToken(user)
                    )
            );
        }

        // Create Customers
        for (int i = 0; i < request.customers(); i++) {

            User user = createUser(
                    "Eval Customer " + (i + 1),
                    Role.CUSTOMER,
                    passwordHash
            );

            CustomerProfile profile =
                    new CustomerProfile(
                            user.getId(),
                            lat,
                            lng
                    );

            customerProfiles.add(profile);

            customers.add(
                    new Actor(
                            user.getId(),
                            jwtService.generateToken(user)
                    )
            );
        }

        // Persist users before their foreign-key profiles.
        userRepository.flush();

        riderRepository.saveAll(riderProfiles);
        restaurantRepository.saveAll(restaurantProfiles);
        customerRepository.saveAll(customerProfiles);

        // Update Redis only after successful database commit.
        TransactionSynchronizationManager.registerSynchronization(

                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {

                        long now = System.currentTimeMillis();

                        for (RiderActor rider : riders) {

                            String riderId =
                                    rider.id().toString();

                            redisTemplate.opsForGeo().add(
                                    RIDER_GEO_KEY,
                                    new Point(lng, lat),
                                    riderId
                            );

                            redisTemplate.opsForZSet().add(
                                    RIDER_LAST_SEEN_KEY,
                                    riderId,
                                    now
                            );
                        }
                    }
                }
        );

        return new ActorsResponse(
                riders,
                restaurants,
                customers
        );
    }

    private User createUser(
            String name,
            Role role,
            String passwordHash
    ) {

        User user = new User();

        user.setName(name);

        user.setEmail(
                "eval-" + UUID.randomUUID()
                        + "@tomato.invalid"
        );

        user.setPassword(passwordHash);
        user.setRole(role);
        user.setEnabled(true);

        return userRepository.save(user);
    }

    // Request DTO

    public record ActorsRequest(

            @NotNull
            @Min(0)
            @Max(1000)
            Integer riders,

            @NotNull
            @Min(0)
            @Max(1000)
            Integer restaurants,

            @NotNull
            @Min(0)
            @Max(1000)
            Integer customers,

            @NotNull
            @Valid
            Near near,

            @JsonProperty("rider_capacity")
            @NotNull
            @Min(1)
            @Max(20)
            Integer riderCapacity

    ) {
    }

    public record Near(

            @NotNull
            @DecimalMin("-85.05112878")
            @DecimalMax("85.05112878")
            Double lat,

            @NotNull
            @DecimalMin("-180")
            @DecimalMax("180")
            Double lng

    ) {
    }

    // Response DTOs

    public record Actor(
            UUID id,
            String token
    ) {
    }

    public record RiderActor(
            UUID id,
            String token,
            int capacity
    ) {
    }

    public record ActorsResponse(
            List<RiderActor> riders,
            List<Actor> restaurants,
            List<Actor> customers
    ) {
    }
}