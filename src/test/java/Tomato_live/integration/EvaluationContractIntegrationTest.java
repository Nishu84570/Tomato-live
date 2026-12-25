package Tomato_live.integration;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
        named = "EVAL_CONTRACT_TEST_ENABLED",
        matches = "true"
)
class EvaluationContractIntegrationTest {

    private static HttpClient client;

    private static URI baseUri;

    private static final JsonMapper mapper =
            JsonMapper.builder().build();

    @BeforeAll
    static void initialize() {

        String baseUrl = System.getenv()
                .getOrDefault(

                        "EVAL_TEST_BASE_URL",

                        "http://localhost:8080"
                );

        baseUri = URI.create(baseUrl);

        String host = baseUri.getHost();

        if (!"http".equalsIgnoreCase(baseUri.getScheme())

                || host == null

                || !(
                    host.equals("localhost")
                    || host.equals("127.0.0.1")
                )

                || baseUri.getUserInfo() != null

                || baseUri.getQuery() != null

                || baseUri.getFragment() != null) {

            throw new IllegalStateException(
                    "Evaluation tests require a local backend"
            );
        }

        client = HttpClient.newBuilder()

                .connectTimeout(Duration.ofSeconds(5))

                .followRedirects(
                        HttpClient.Redirect.NEVER
                )

                .build();
    }

    @Test
    void shouldExposeApiDocumentation()
            throws Exception {

        HttpResponse<String> response =
                get("/docs", null);

        int status = response.statusCode();

        assertTrue(

                status == 200

                        || status == 301

                        || status == 302

                        || status == 307

                        || status == 308,

                "Required /docs endpoint is unavailable"
        );
    }

    @Test
    void shouldProtectOrderDetails()
            throws Exception {

        HttpResponse<String> response = get(

                "/api/orders/" + UUID.randomUUID(),

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldProtectOrderCreation()
            throws Exception {

        HttpResponse<String> response = post(

                "/api/orders",

                "{}",

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldProtectOrderHistory()
            throws Exception {

        HttpResponse<String> response = get(

                "/api/orders/history",

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldProtectRiderOffers()
            throws Exception {

        UUID riderId = UUID.randomUUID();

        HttpResponse<String> response = get(

                "/api/riders/" + riderId + "/offers",

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldProtectAiSupport()
            throws Exception {

        HttpResponse<String> response = post(

                "/api/support/ask",

                """
                {
                    "question": "Where is my order?"
                }
                """,

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldProtectOperationsDashboard()
            throws Exception {

        HttpResponse<String> response = get(

                "/api/ops/overview",

                null
        );

        assertUnauthorized(response);
    }

    @Test
    void shouldRejectUnsignedPaymentWebhook()
            throws Exception {

        String body = """
                {
                    "id": "evt_unsigned_test",
                    "type": "payment.succeeded",
                    "data": {
                        "order_id": "%s",
                        "amount": 250.00
                    }
                }
                """.formatted(UUID.randomUUID());

        HttpResponse<String> response = post(

                "/api/payments/webhook",

                body,

                null
        );

        assertTrue(

                response.statusCode() == 400

                        || response.statusCode() == 401

                        || response.statusCode() == 403,

                "Unsigned webhook must be rejected"
        );
    }

    @Test
    void shouldReturnJsonErrorForInvalidSupportQuestion()
            throws Exception {

        String token = requireCustomerToken();

        HttpResponse<String> response = post(

                "/api/support/ask",

                """
                {
                    "question": ""
                }
                """,

                token
        );

        assertEquals(
                400,
                response.statusCode()
        );

        JsonNode body = mapper.readTree(
                response.body()
        );

        assertNotNull(body);

        assertTrue(body.isObject());

        assertTrue(
                body.has("error"),
                "Expected standardized error response"
        );

        assertTrue(
                body.path("error").hasNonNull("code")
        );

        assertTrue(
                body.path("error").hasNonNull("message")
        );
    }

    @Test
    void shouldPreventCustomerFromAccessingAdminApis()
            throws Exception {

        HttpResponse<String> response = get(

                "/api/ops/overview",

                requireCustomerToken()
        );

        assertEquals(
                403,
                response.statusCode()
        );
    }

    @Test
    void shouldExposeEvaluationActorEndpoint()
            throws Exception {

        // Invalid input avoids provisioning test actors.

        HttpResponse<String> response = post(

                "/api/eval/actors",

                "{",

                null
        );

        assertEquals(

                400,

                response.statusCode(),

                "Evaluation endpoint must be enabled "
                        + "on the test backend"
        );
    }

    private static HttpResponse<String> get(

            String path,

            String token

    ) throws Exception {

        HttpRequest request = requestBuilder(

                path,

                token

        ).GET().build();

        return client.send(

                request,

                HttpResponse.BodyHandlers.ofString()
        );
    }

    private static HttpResponse<String> post(

            String path,

            String body,

            String token

    ) throws Exception {

        HttpRequest request = requestBuilder(

                path,

                token

        )

                .header(
                        "Content-Type",
                        "application/json"
                )

                .header(
                        "Idempotency-Key",
                        UUID.randomUUID().toString()
                )

                .POST(
                        HttpRequest.BodyPublishers.ofString(
                                body
                        )
                )

                .build();

        return client.send(

                request,

                HttpResponse.BodyHandlers.ofString()
        );
    }

    private static HttpRequest.Builder requestBuilder(

            String path,

            String token

    ) {

        HttpRequest.Builder builder =
                HttpRequest.newBuilder(
                        baseUri.resolve(path)
                )

                .timeout(Duration.ofSeconds(15))

                .header(
                        "Accept",
                        "application/json"
                );

        if (token != null && !token.isBlank()) {

            builder.header(

                    "Authorization",

                    "Bearer " + token
            );
        }

        return builder;
    }

    private static String requireCustomerToken() {

        String token = System.getenv(
                "EVAL_TEST_CUSTOMER_TOKEN"
        );

        assertNotNull(
                token,
                "Test customer JWT is required"
        );

        assertFalse(token.isBlank());

        return token;
    }

    private static void assertUnauthorized(
            HttpResponse<String> response
    ) {

        assertTrue(

                response.statusCode() == 401

                        || response.statusCode() == 403,

                "Protected endpoint returned HTTP "
                        + response.statusCode()
        );
    }
}