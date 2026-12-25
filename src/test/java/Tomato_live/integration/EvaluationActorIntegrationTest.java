package Tomato_live.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "EVAL_CONTRACT_TEST_ENABLED",
        matches = "true"
)
class EvaluationActorIntegrationTest {

    private EvaluationApiClient api;

    @BeforeEach
    void setUp() {

        api = new EvaluationApiClient();
    }

    @Test
    void shouldProvisionRequestedActorCounts()
            throws Exception {

        JsonNode response =
                api.createActors(3, 2, 2, 2);

        assertEquals(
                3,
                response.path("riders").size()
        );

        assertEquals(
                2,
                response.path("restaurants").size()
        );

        assertEquals(
                2,
                response.path("customers").size()
        );
    }

    @Test
    void shouldReturnRequestedRiderCapacity()
            throws Exception {

        JsonNode response =
                api.createActors(3, 0, 0, 2);

        for (JsonNode rider : response.path("riders")) {

            assertEquals(
                    2,
                    rider.path("capacity").asInt()
            );
        }
    }

    @Test
    void shouldGenerateUniqueActorIds()
            throws Exception {

        JsonNode response =
                api.createActors(2, 2, 2, 1);

        Set<UUID> ids = new HashSet<>();

        for (
                String category :
                new String[]{
                        "riders",
                        "restaurants",
                        "customers"
                }
        ) {

            for (JsonNode actor : response.path(category)) {

                UUID id = UUID.fromString(
                        actor.path("id").asText()
                );

                assertTrue(
                        ids.add(id),
                        "Duplicate actor ID"
                );

                assertFalse(
                        actor.path("token")
                                .asText()
                                .isBlank()
                );
            }
        }

        assertEquals(6, ids.size());
    }

    @Test
    void shouldReturnUsableRiderToken()
            throws Exception {

        JsonNode actors =
                api.createActors(1, 0, 0, 1);

        var rider = api.actor(
                actors,
                "riders",
                0
        );

        api.pingRider(rider);

        JsonNode offers = api.getOffers(rider);

        assertTrue(offers.isArray());
    }

    @Test
    void shouldReturnUsableCustomerToken()
            throws Exception {

        JsonNode actors =
                api.createActors(0, 0, 1, 1);

        var customer = api.actor(
                actors,
                "customers",
                0
        );

        var response = api.get(
                "/api/orders/history",
                customer.token()
        );

        assertEquals(200, response.statusCode());
    }

    @Test
    void shouldPreventRiderImpersonation()
            throws Exception {

        JsonNode actors =
                api.createActors(2, 0, 0, 1);

        var first = api.actor(
                actors,
                "riders",
                0
        );

        var second = api.actor(
                actors,
                "riders",
                1
        );

        var response = api.get(
                "/api/riders/"
                        + second.id()
                        + "/offers",
                first.token()
        );

        assertEquals(403, response.statusCode());
    }

    @Test
    void shouldPreventCustomerFromUpdatingRiderLocation()
            throws Exception {

        JsonNode actors =
                api.createActors(1, 0, 1, 1);

        var rider = api.actor(
                actors,
                "riders",
                0
        );

        var customer = api.actor(
                actors,
                "customers",
                0
        );

        var response = api.post(
                "/api/riders/"
                        + rider.id()
                        + "/location",
                """
                {
                    "lat": 28.9845,
                    "lng": 77.7064
                }
                """,
                customer.token()
        );

        assertEquals(403, response.statusCode());
    }

    @Test
    void shouldRejectInvalidRiderCapacity()
            throws Exception {

        var response = api.post(
                "/api/eval/actors",
                """
                {
                    "riders": 1,
                    "restaurants": 1,
                    "customers": 1,
                    "rider_capacity": 0,
                    "near": {
                        "lat": 28.9845,
                        "lng": 77.7064
                    }
                }
                """,
                null
        );

        assertEquals(400, response.statusCode());
    }

    @Test
    void shouldRejectInvalidCoordinates()
            throws Exception {

        var response = api.post(
                "/api/eval/actors",
                """
                {
                    "riders": 1,
                    "restaurants": 1,
                    "customers": 1,
                    "rider_capacity": 2,
                    "near": {
                        "lat": 100,
                        "lng": 77.7064
                    }
                }
                """,
                null
        );

        assertEquals(400, response.statusCode());
    }

    @Test
    void shouldRejectNegativeActorCount()
            throws Exception {

        var response = api.post(
                "/api/eval/actors",
                """
                {
                    "riders": -1,
                    "restaurants": 1,
                    "customers": 1,
                    "rider_capacity": 2,
                    "near": {
                        "lat": 28.9845,
                        "lng": 77.7064
                    }
                }
                """,
                null
        );

        assertEquals(400, response.statusCode());
    }
}