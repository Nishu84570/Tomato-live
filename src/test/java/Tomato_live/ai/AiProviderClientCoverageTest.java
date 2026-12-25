package Tomato_live.ai;

import Tomato_live.support.SupportToolRegistry.ToolDefinition;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;

import java.time.Duration;

import java.util.List;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiProviderClientCoverageTest {

    private static final String STATUS_TOOL =
            "get_order_status";

    private static final String DELAY_TOOL =
            "classify_order_delay";

    private final List<ToolDefinition> tools = List.of(

            new ToolDefinition(
                    STATUS_TOOL,
                    "Retrieve authorized order status"
            ),

            new ToolDefinition(
                    DELAY_TOOL,
                    "Classify operational delay"
            )
    );

    private HttpClient httpClient;

    private JsonMapper mapper;

    private AiProviderClient client;

    @BeforeEach
    void setUp() {

        httpClient = mock(HttpClient.class);

        mapper = JsonMapper.builder().build();

        client = createClient(
                true,
                "test-key-not-real",
                "gemini-test-model",
                10,
                2
        );
    }

    @Test
    void shouldSkipDisabledAiProvider() {

        var disabled = createClient(
                false, "fake", "model", 10, 2
        );

        assertTrue(

                disabled.selectTools(
                        "Where is my order?",
                        tools
                ).isEmpty()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldSkipMissingApiKey() {

        for (String key : new String[]{null, "", "   "}) {

            var unavailable =
                    createClient(
                            true, key, "model", 10, 2
                    );

            assertTrue(

                    unavailable.selectTools(
                            "Track order",
                            tools
                    ).isEmpty()
            );
        }

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldSkipProviderWhenNoToolsAreAvailable() {

        assertTrue(

                client.selectTools(

                        "Track order",

                        List.of()

                ).isEmpty()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectInvalidModelConfiguration() {

        var invalid = createClient(

                true,

                "fake",

                "../invalid/model",

                10,

                2
        );

        assertTrue(

                invalid.selectTools("Track", tools)

                        .isEmpty()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldExtractAllowedFunctionCalls()
            throws Exception {

        stubResponse(200, """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "functionCall": {
                              "name": "get_order_status",
                              "args": {}
                            }
                          },
                          {
                            "functionCall": {
                              "name": "classify_order_delay",
                              "args": {}
                            }
                          }
                        ]
                      }
                    }
                  ]
                }
                """);

        assertEquals(

                List.of(STATUS_TOOL, DELAY_TOOL),

                client.selectTools(
                        "Where is my order?",
                        tools
                )
        );

        var captor =
                ArgumentCaptor.forClass(HttpRequest.class);

        verify(httpClient).send(

                captor.capture(),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );

        HttpRequest request = captor.getValue();

        assertEquals("POST", request.method());

        assertEquals(

                "generativelanguage.googleapis.com",

                request.uri().getHost()
        );

        assertEquals(

                "test-key-not-real",

                request.headers()

                        .firstValue("x-goog-api-key")

                        .orElseThrow()
        );

        assertEquals(

                Duration.ofSeconds(10),

                request.timeout().orElseThrow()
        );
    }

    @Test
    void shouldRejectUnknownToolsAndDeduplicateAllowedTools()
            throws Exception {

        stubResponse(200, """
                {
                  "candidates": [{
                    "content": {
                      "parts": [
                        {
                          "functionCall": {
                            "name": "delete_order",
                            "args": {}
                          }
                        },
                        {
                          "functionCall": {
                            "name": "get_order_status",
                            "args": {}
                          }
                        },
                        {
                          "functionCall": {
                            "name": "get_order_status",
                            "args": {}
                          }
                        }
                      ]
                    }
                  }]
                }
                """);

        assertEquals(

                List.of(STATUS_TOOL),

                client.selectTools("Track", tools)
        );
    }

    @Test
    void shouldRejectModelSuppliedOrderArguments()
            throws Exception {

        stubResponse(200, """
                {
                  "candidates": [{
                    "content": {
                      "parts": [
                        {
                          "functionCall": {
                            "name": "get_order_status",
                            "args": {
                              "order_id": "another-customer-order"
                            }
                          }
                        },
                        {
                          "functionCall": {
                            "name": "classify_order_delay",
                            "args": {}
                          }
                        }
                      ]
                    }
                  }]
                }
                """);

        assertEquals(

                List.of(DELAY_TOOL),

                client.selectTools("Track", tools)
        );
    }

    @Test
    void shouldIgnoreTextOnlyProviderResponse()
            throws Exception {

        stubResponse(200, """
                {
                  "candidates": [{
                    "content": {
                      "parts": [
                        {
                          "text": "Your order is definitely delivered."
                        }
                      ]
                    }
                  }]
                }
                """);

        assertTrue(

                client.selectTools("Track", tools)

                        .isEmpty()
        );
    }

    @Test
    void shouldHandleMissingProviderCandidates()
            throws Exception {

        for (String body : List.of(

                "{}",

                "null",

                "{\"candidates\":[]}",

                "{\"candidates\":[null]}",

                "{\"candidates\":[{}]}",

                "{\"candidates\":[{\"content\":{}}]}"

        )) {

            stubResponse(200, body);

            assertTrue(

                    client.selectTools("Track", tools)

                            .isEmpty()
            );
        }
    }

    @Test
    void shouldFallbackOnProviderHttpErrors()
            throws Exception {

        for (int status : new int[]{
                401, 403, 429, 500, 503
        }) {

            stubResponse(status, "{}");

            assertTrue(

                    client.selectTools("Track", tools)

                            .isEmpty()
            );
        }
    }

    @Test
    void shouldFallbackOnMalformedProviderJson()
            throws Exception {

        stubResponse(200, "invalid-json");

        assertTrue(

                client.selectTools("Track", tools)

                        .isEmpty()
        );
    }

    @Test
    void shouldFallbackOnNetworkFailure()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenThrow(new IOException("Network failure"));

        assertTrue(

                client.selectTools("Track", tools)

                        .isEmpty()
        );
    }

    @Test
    void shouldFallbackOnProviderTimeout()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenThrow(new HttpTimeoutException("Timeout"));

        assertTrue(

                client.selectTools("Track", tools)

                        .isEmpty()
        );
    }

    @Test
    void shouldRestoreThreadInterruptFlag()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenThrow(new InterruptedException());

        try {

            assertTrue(

                    client.selectTools("Track", tools)

                            .isEmpty()
            );

            assertTrue(
                    Thread.currentThread().isInterrupted()
            );

        } finally {

            Thread.interrupted();
        }
    }

    @Test
    void shouldReleaseConcurrencyPermitAfterFailure()
            throws Exception {

        var limited = createClient(

                true,

                "fake",

                "model",

                10,

                1
        );

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenThrow(new IOException("First request failed"));

        assertTrue(

                limited.selectTools("Track", tools)

                        .isEmpty()
        );

        reset(httpClient);

        stubResponse(200, successfulBody());

        assertEquals(

                List.of(STATUS_TOOL),

                limited.selectTools("Track again", tools)
        );
    }

    @Test
    void shouldLimitConcurrentProviderRequests()
            throws Exception {

        var limited = createClient(

                true,

                "fake",

                "model",

                10,

                1
        );

        CountDownLatch entered =
                new CountDownLatch(1);

        CountDownLatch release =
                new CountDownLatch(1);

        HttpResponse<String> providerResponse =
                mockResponse(200, successfulBody());

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenAnswer(invocation -> {

            entered.countDown();

            if (!release.await(5, TimeUnit.SECONDS)) {

                throw new IOException(
                        "Test response release timed out"
                );
            }

            return providerResponse;
        });

        var executor = Executors.newSingleThreadExecutor();

        try {

            var first = executor.submit(

                    () -> limited.selectTools(
                            "First request",
                            tools
                    )
            );

            assertTrue(

                    entered.await(5, TimeUnit.SECONDS)
            );

            assertTrue(

                    limited.selectTools(
                            "Second request",
                            tools
                    ).isEmpty()
            );

            release.countDown();

            assertEquals(

                    List.of(STATUS_TOOL),

                    first.get(5, TimeUnit.SECONDS)
            );

            verify(httpClient, times(1)).send(

                    any(HttpRequest.class),

                    ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
            );

        } finally {

            release.countDown();

            executor.shutdownNow();

            executor.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            );
        }
    }

    @Test
    void shouldNotExposeApiKeyThroughPropertiesToString() {

        AiProperties properties = new AiProperties(

                true,

                "private-test-secret",

                "model",

                10,

                2
        );

        assertFalse(

                properties.toString()

                        .contains("private-test-secret")
        );

        assertTrue(

                properties.toString()

                        .contains("REDACTED")
        );
    }

    private AiProviderClient createClient(

            boolean enabled,

            String apiKey,

            String model,

            int timeout,

            int concurrency

    ) {

        return new AiProviderClient(

                httpClient,

                mapper,

                new AiProperties(

                        enabled,

                        apiKey,

                        model,

                        timeout,

                        concurrency
                )
        );
    }

    private void stubResponse(

            int status,

            String body

    ) throws Exception {

        HttpResponse<String> response =
                mockResponse(status, body);

        when(httpClient.send(

                any(HttpRequest.class),

                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()

        )).thenReturn(response);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> mockResponse(

            int status,

            String body

    ) {

        HttpResponse<String> response =
                mock(HttpResponse.class);

        when(response.statusCode())
                .thenReturn(status);

        when(response.body())
                .thenReturn(body);

        return response;
    }

    private String successfulBody() {

        return """
                {
                  "candidates": [{
                    "content": {
                      "parts": [{
                        "functionCall": {
                          "name": "get_order_status",
                          "args": {}
                        }
                      }]
                    }
                  }]
                }
                """;
    }
}