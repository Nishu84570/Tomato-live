package Tomato_live.load;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.UUID;

public final class LoadSimulationClient {

    private final HttpClient httpClient;

    private final LoadSimulationProperties properties;

    public LoadSimulationClient(
            LoadSimulationProperties properties
    ) {

        this(
                properties,

                HttpClient.newBuilder()

                        .connectTimeout(
                                Duration.ofSeconds(5)
                        )

                        .followRedirects(
                                HttpClient.Redirect.NEVER
                        )

                        .version(
                                HttpClient.Version.HTTP_1_1
                        )

                        .build()
        );
    }

    // Constructor for automated unit testing
    LoadSimulationClient(

            LoadSimulationProperties properties,

            HttpClient httpClient

    ) {

        this.properties = properties;

        this.httpClient = httpClient;
    }

    // Backward-compatible method
    public RequestResult executeRequest() {

        return executeRequest(0);
    }

    public RequestResult executeRequest(
            int workerIndex
    ) {

        String token = properties.tokenForWorker(
                workerIndex
        );

        if (properties.isOrderCreationMode()) {

            return createOrder(

                    UUID.randomUUID().toString(),

                    token
            );
        }

        return readOrders(token);
    }

    public RequestResult createOrder(
            String idempotencyKey
    ) {

        return createOrder(

                idempotencyKey,

                properties.tokenForWorker(0)
        );
    }

    public RequestResult createOrder(

            String idempotencyKey,

            String customerToken

    ) {

        HttpRequest request = baseRequest(

                "/api/orders",

                customerToken
        )

                .header(
                        "Content-Type",
                        "application/json"
                )

                .header(
                        "Idempotency-Key",
                        idempotencyKey
                )

                .POST(
                        HttpRequest.BodyPublishers.ofString(
                                properties.orderPayload()
                        )
                )

                .build();

        return execute(request);
    }

    public RequestResult readOrders() {

        return readOrders(
                properties.tokenForWorker(0)
        );
    }

    public RequestResult readOrders(
            String customerToken
    ) {

        HttpRequest request = baseRequest(

                properties.readPath(),

                customerToken
        )

                .GET()

                .build();

        return execute(request);
    }

    private HttpRequest.Builder baseRequest(

            String path,

            String customerToken

    ) {

        if (customerToken == null
                || customerToken.isBlank()) {

            throw new IllegalArgumentException(
                    "Customer token is required"
            );
        }

        URI uri = properties.baseUri().resolve(path);

        return HttpRequest.newBuilder(uri)

                .timeout(
                        Duration.ofSeconds(
                                properties.timeoutSeconds()
                        )
                )

                .header(
                        "Authorization",
                        "Bearer " + customerToken
                )

                .header(
                        "Accept",
                        "application/json"
                );
    }

    private RequestResult execute(
            HttpRequest request
    ) {

        long start = System.nanoTime();

        try {

            HttpResponse<Void> response =
                    httpClient.send(

                            request,

                            HttpResponse.BodyHandlers
                                    .discarding()
                    );

            return new RequestResult(

                    response.statusCode(),

                    elapsedMillis(start),

                    null
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            return new RequestResult(

                    0,

                    elapsedMillis(start),

                    "INTERRUPTED"
            );

        } catch (HttpTimeoutException exception) {

            return new RequestResult(

                    0,

                    elapsedMillis(start),

                    "TIMEOUT"
            );

        } catch (Exception exception) {

            return new RequestResult(

                    0,

                    elapsedMillis(start),

                    exception.getClass().getSimpleName()
            );
        }
    }

    private double elapsedMillis(long start) {

        return (System.nanoTime() - start)
                / 1_000_000.0;
    }

    public record RequestResult(

            int statusCode,

            double latencyMillis,

            String error

    ) {

        public boolean successful() {

            return error == null
                    && statusCode >= 200
                    && statusCode < 300;
        }

        public boolean rateLimited() {

            return statusCode == 429;
        }

        public boolean serverError() {

            return statusCode >= 500
                    && statusCode < 600;
        }

        public boolean transportFailure() {

            return statusCode == 0;
        }
    }
}