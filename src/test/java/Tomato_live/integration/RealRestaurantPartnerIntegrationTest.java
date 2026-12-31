package Tomato_live.integration;

import Tomato_live.realworld.RealRestaurantPartnerService;
import Tomato_live.realworld.RealWorldAccessService;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RealRestaurantPartnerIntegrationTest
        extends IntegrationTestConfiguration {

    private RealRestaurantPartnerService service() {

        return new RealRestaurantPartnerService(
            jdbc,
            new RealWorldAccessService(jdbc)
        );
    }

    private UUID verifiedCustomer() {

        UUID id = createCustomer();

        jdbc.update("""
                UPDATE users
                SET email_verified_at = clock_timestamp(),
                    real_world_enrolled_at = clock_timestamp()
                WHERE id = ?
                """,
                id
        );

        return id;
    }

    private Jwt token(
            UUID user,
            String role,
            String world
    ) {

        Long version = jdbc.queryForObject(
            "SELECT auth_version FROM users WHERE id = ?",
            Long.class,
            user
        );

        return Jwt.withTokenValue("partner-test-token")
            .header("alg", "HS256")
            .subject(user.toString())
            .claim("role", role)
            .claim("world", world)
            .claim("av", version)
            .build();
    }

    @Test
    void applicationRequiresVerifiedRealAccount() {

        transaction.executeWithoutResult(status -> {

            var s = service();

            UUID verified = verifiedCustomer();
            UUID unverified = createCustomer();

            var request = new RealRestaurantPartnerService.ApplyRequest(
                "Test Kitchen",
                "Test City",
                "Sandbox kitchen"
            );

            assertThrows(
                ResponseStatusException.class,
                () -> s.apply(
                    token(verified, "CUSTOMER", "VIRTUAL"),
                    request
                )
            );

            assertThrows(
                ResponseStatusException.class,
                () -> s.apply(
                    token(unverified, "CUSTOMER", "REAL"),
                    request
                )
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void approvedOwnerCanPublishButOtherCustomerCannot() {

        transaction.executeWithoutResult(status -> {

            var s = service();

            Jwt owner = token(
                verifiedCustomer(), "CUSTOMER", "REAL"
            );

            Jwt outsider = token(
                verifiedCustomer(), "CUSTOMER", "REAL"
            );

            Jwt admin = token(
                createUser("ADMIN"), "ADMIN", "VIRTUAL"
            );

            var request = new RealRestaurantPartnerService.ApplyRequest(
                "Partner Test Kitchen",
                "Test City",
                "Sandbox only"
            );

            var application = s.apply(owner, request);

            assertEquals("PENDING", application.status());
            assertEquals(
                application.id(),
                s.apply(owner, request).id()
            );

            assertTrue(s.restaurants(owner).isEmpty());

            var approval =
                new RealRestaurantPartnerService.ReviewRequest(
                    "APPROVE", "Sandbox approval"
                );

            assertThrows(
                ResponseStatusException.class,
                () -> s.review(owner, application.id(), approval)
            );

            var approved = s.review(
                admin, application.id(), approval
            );

            assertEquals("APPROVED", approved.status());
            assertNotNull(approved.restaurantId());

            UUID restaurant = approved.restaurantId();

            assertEquals(
                restaurant,
                s.review(admin, application.id(), approval)
                    .restaurantId()
            );

            assertFalse(s.restaurants(owner).getFirst().active());
            assertTrue(s.restaurants(outsider).isEmpty());

            var menu =
                new RealRestaurantPartnerService.MenuRequest(
                    "Test Burger",
                    "Sandbox food item",
                    14900
                );

            assertThrows(
                ResponseStatusException.class,
                () -> s.addMenu(outsider, restaurant, menu)
            );

            assertThrows(
                ResponseStatusException.class,
                () -> s.publish(
                    owner,
                    restaurant,
                    new RealRestaurantPartnerService.PublishRequest(true)
                )
            );

            var item = s.addMenu(owner, restaurant, menu);

            assertEquals(
                item.id(),
                s.addMenu(owner, restaurant, menu).id()
            );

            assertEquals(1, s.menu(
                owner, restaurant, 20, 0
            ).size());

            assertThrows(
                ResponseStatusException.class,
                () -> s.menu(outsider, restaurant, 20, 0)
            );

            var published = s.publish(
                owner,
                restaurant,
                new RealRestaurantPartnerService.PublishRequest(true)
            );

            assertTrue(published.active());

            assertEquals(
                "TEST",
                jdbc.queryForObject("""
                    SELECT environment
                    FROM real_restaurants
                    WHERE id = ?
                    """,
                    String.class,
                    restaurant
                )
            );

            assertFalse(
                s.publish(
                    owner,
                    restaurant,
                    new RealRestaurantPartnerService.PublishRequest(false)
                ).active()
            );

            status.setRollbackOnly();
        });
    }

    @Test
    void rejectedApplicationCannotGrantOwnership() {

        transaction.executeWithoutResult(status -> {

            var s = service();

            Jwt owner = token(
                verifiedCustomer(), "CUSTOMER", "REAL"
            );

            Jwt admin = token(
                createUser("ADMIN"), "ADMIN", "VIRTUAL"
            );

            var request = new RealRestaurantPartnerService.ApplyRequest(
                "Rejected Kitchen",
                "Test City",
                "Sandbox application"
            );

            var application = s.apply(owner, request);

            var rejected = s.review(
                admin,
                application.id(),
                new RealRestaurantPartnerService.ReviewRequest(
                    "REJECT", "Test review rejected"
                )
            );

            assertEquals("REJECTED", rejected.status());
            assertNull(rejected.restaurantId());
            assertTrue(s.restaurants(owner).isEmpty());

            assertNotEquals(
                application.id(),
                s.apply(owner, request).id()
            );

            status.setRollbackOnly();
        });
    }
}
