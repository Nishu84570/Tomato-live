package Tomato_live.load;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import java.io.IOException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

import static org.mockito.ArgumentMatchers.any;

import static org.mockito.Mockito.*;

class LoadSimulationClientTest {

    private HttpClient httpClient;

    private HttpResponse<Void> response;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {

        httpClient = mock(HttpClient.class);

        response = mock(HttpResponse.class);
    }

    @Test
    void shouldExecuteReadRequest()
            throws Exception {

        mockResponse(200);

        var client = client("");

        var result = client.executeRequest(0);

        assertTrue(result.successful());

        assertEquals(
                200,
                result.statusCode()
        );

        HttpRequest request = captureRequest();

        assertEquals(
                "GET",
                request.method()
        );

        assertEquals(

                "/api/orders/history",

                request.uri().getPath()
        );
    }

    @Test
    void shouldUseCorrectCustomerToken()
            throws Exception {

        mockResponse(200);

        var client = client("");

        client.executeRequest(1);

        HttpRequest request = captureRequest();

        assertEquals(

                "Bearer token-two",

                request.headers()

                        .firstValue("Authorization")

                        .orElseThrow()
        );
    }

    @Test
    void shouldExecuteOrderCreationRequest()
            throws Exception {

        mockResponse(201);

        var client = client(
                "{\"total\":250}"
        );

        var result = client.executeRequest(0);

        assertTrue(
                result.successful()
        );

        assertEquals(
                201,
                result.statusCode()
        );

        HttpRequest request = captureRequest();

        assertEquals(
                "POST",
                request.method()
        );

        assertEquals(
                "/api/orders",
                request.uri().getPath()
        );

        assertEquals(

                "application/json",

                request.headers()

                        .firstValue("Content-Type")

                        .orElseThrow()
        );
    }

    @Test
    void shouldGenerateUniqueIdempotencyKeys()
            throws Exception {

        mockResponse(201);

        var client = client(
                "{\"total\":250}"
        );

        client.executeRequest(0);

        client.executeRequest(0);

        ArgumentCaptor<HttpRequest> captor =
                ArgumentCaptor.forClass(
                        HttpRequest.class
                );

        verify(httpClient, times(2)).send(

                captor.capture(),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()
        );

        List<HttpRequest> requests =
                captor.getAllValues();

        String firstKey = requests.get(0)

                .headers()

                .firstValue("Idempotency-Key")

                .orElseThrow();

        String secondKey = requests.get(1)

                .headers()

                .firstValue("Idempotency-Key")

                .orElseThrow();

        assertNotEquals(
                firstKey,
                secondKey
        );
    }

    @Test
    void shouldPreserveProvidedIdempotencyKey()
            throws Exception {

        mockResponse(201);

        var client = client(
                "{\"total\":250}"
        );

        client.createOrder(

                "fixed-idempotency-key",

                "token-one"
        );

        HttpRequest request = captureRequest();

        assertEquals(

                "fixed-idempotency-key",

                request.headers()

                        .firstValue("Idempotency-Key")

                        .orElseThrow()
        );
    }

    @Test
    void shouldIdentifyRateLimiting()
            throws Exception {

        mockResponse(429);

        var result = client("")
                .executeRequest(0);

        assertTrue(
                result.rateLimited()
        );

        assertFalse(
                result.successful()
        );
    }

    @Test
    void shouldIdentifyServerErrors()
            throws Exception {

        mockResponse(503);

        var result = client("")
                .executeRequest(0);

        assertTrue(
                result.serverError()
        );

        assertFalse(
                result.successful()
        );
    }

    @Test
    void shouldIdentifyUnauthorizedResponse()
            throws Exception {

        mockResponse(401);

        var result = client("")
                .executeRequest(0);

        assertEquals(
                401,
                result.statusCode()
        );

        assertFalse(
                result.successful()
        );

        assertFalse(
                result.serverError()
        );
    }

    @Test
    void shouldHandleRequestTimeout()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()

        )).thenThrow(

                new HttpTimeoutException(
                        "Request timed out"
                )
        );

        var result = client("")
                .executeRequest(0);

        assertTrue(
                result.transportFailure()
        );

        assertEquals(
                "TIMEOUT",
                result.error()
        );
    }

    @Test
    void shouldHandleNetworkFailure()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()

        )).thenThrow(

                new IOException(
                        "Network unavailable"
                )
        );

        var result = client("")
                .executeRequest(0);

        assertTrue(
                result.transportFailure()
        );

        assertEquals(
                "IOException",
                result.error()
        );
    }

    @Test
    void shouldPreserveThreadInterruption()
            throws Exception {

        when(httpClient.send(

                any(HttpRequest.class),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()

        )).thenThrow(

                new InterruptedException(
                        "Interrupted"
                )
        );

        try {

            var result = client("")
                    .executeRequest(0);

            assertTrue(
                    result.transportFailure()
            );

            assertEquals(
                    "INTERRUPTED",
                    result.error()
            );

            assertTrue(

                    Thread.currentThread()
                            .isInterrupted()
            );

        } finally {

            Thread.interrupted();
        }
    }

    @Test
    void shouldRejectBlankCustomerToken() {

        var client = client("");

        assertThrows(

                IllegalArgumentException.class,

                () -> client.readOrders("")
        );

        verifyNoInteractions(httpClient);
    }

    private void mockResponse(int status)
            throws Exception {

        when(response.statusCode())
                .thenReturn(status);

        when(httpClient.send(

                any(HttpRequest.class),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()

        )).thenReturn(response);
    }

    private HttpRequest captureRequest()
            throws Exception {

        ArgumentCaptor<HttpRequest> captor =
                ArgumentCaptor.forClass(
                        HttpRequest.class
                );

        verify(httpClient).send(

                captor.capture(),

                org.mockito.ArgumentMatchers
                        .<HttpResponse.BodyHandler<Void>>any()
        );

        return captor.getValue();
    }

    private LoadSimulationClient client(
            String payload
    ) {

        var properties = new LoadSimulationProperties(

                true,

                URI.create(
                        "http://localhost:8081"
                ),

                200,

                20,

                15,

                "",

                payload,

                "/api/orders/history",

                List.of(
                        "token-one",
                        "token-two"
                )
        );

        return new LoadSimulationClient(

                properties,

                httpClient
        );
    }
}