package Tomato_live.load;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

public record LoadSimulationProperties(

        boolean enabled,
        URI baseUri,
        int totalRequests,
        int concurrentWorkers,
        int timeoutSeconds,
        String customerToken,
        String orderPayload,
        String readPath,
        List<String> customerTokens

) {

    public LoadSimulationProperties {

        if (baseUri == null) {
            throw new IllegalArgumentException(
                    "Base URI is required"
            );
        }

        String host = baseUri.getHost();

        if (!"http".equalsIgnoreCase(baseUri.getScheme())
                || host == null
                || !(host.equals("localhost")
                || host.equals("127.0.0.1"))
                || baseUri.getUserInfo() != null
                || baseUri.getQuery() != null
                || baseUri.getFragment() != null) {

            throw new IllegalArgumentException(
                    "Load testing is restricted to localhost"
            );
        }

        if (totalRequests < 1 || totalRequests > 10000) {
            throw new IllegalArgumentException(
                    "Total requests must be between 1 and 10000"
            );
        }

        if (concurrentWorkers < 1
                || concurrentWorkers > 100) {

            throw new IllegalArgumentException(
                    "Workers must be between 1 and 100"
            );
        }

        if (timeoutSeconds < 1 || timeoutSeconds > 60) {
            throw new IllegalArgumentException(
                    "Timeout must be between 1 and 60 seconds"
            );
        }

        if (readPath == null
                || !readPath.startsWith("/api/")
                || readPath.contains("..")
                || readPath.contains("#")) {

            throw new IllegalArgumentException(
                    "Invalid read endpoint"
            );
        }

        customerTokens = customerTokens == null

                ? List.of()

                : customerTokens.stream()
                        .filter(token -> token != null)
                        .map(String::trim)
                        .filter(token -> !token.isBlank())
                        .distinct()
                        .toList();

        if (customerTokens.size() > 100) {

            throw new IllegalArgumentException(
                    "Maximum 100 customer tokens are supported"
            );
        }
    }

    // Backward-compatible constructor
    public LoadSimulationProperties(

            boolean enabled,
            URI baseUri,
            int totalRequests,
            int concurrentWorkers,
            int timeoutSeconds,
            String customerToken,
            String orderPayload,
            String readPath

    ) {

        this(
                enabled,
                baseUri,
                totalRequests,
                concurrentWorkers,
                timeoutSeconds,
                customerToken,
                orderPayload,
                readPath,
                List.of()
        );
    }

    public static LoadSimulationProperties fromEnvironment() {

        String rawTokens = env(
                "LOAD_TEST_CUSTOMER_TOKENS",
                ""
        );

        List<String> tokens = Arrays.stream(
                        rawTokens.split(",")
                )
                .map(String::trim)
                .filter(token -> !token.isBlank())
                .toList();

        return new LoadSimulationProperties(

                Boolean.parseBoolean(
                        env("LOAD_TEST_ENABLED", "false")
                ),

                URI.create(
                        env(
                                "LOAD_TEST_BASE_URL",
                                "http://localhost:8080"
                        )
                ),

                Integer.parseInt(
                        env("LOAD_TEST_REQUESTS", "200")
                ),

                Integer.parseInt(
                        env("LOAD_TEST_WORKERS", "20")
                ),

                Integer.parseInt(
                        env("LOAD_TEST_TIMEOUT", "15")
                ),

                env("LOAD_TEST_CUSTOMER_TOKEN", ""),

                env("LOAD_TEST_ORDER_PAYLOAD", ""),

                env(
                        "LOAD_TEST_READ_PATH",
                        "/api/orders/history"
                ),

                tokens
        );
    }

    public boolean isOrderCreationMode() {

        return orderPayload != null
                && !orderPayload.isBlank();
    }

    public boolean isMultiCustomerMode() {

        return effectiveTokens().size() > 1;
    }

    public int customerCount() {

        return effectiveTokens().size();
    }

    public List<String> effectiveTokens() {

        if (!customerTokens.isEmpty()) {
            return customerTokens;
        }

        if (customerToken != null
                && !customerToken.isBlank()) {

            return List.of(customerToken.trim());
        }

        return List.of();
    }

    public String tokenForWorker(int workerIndex) {

        if (workerIndex < 0) {

            throw new IllegalArgumentException(
                    "Worker index cannot be negative"
            );
        }

        List<String> tokens = effectiveTokens();

        if (tokens.isEmpty()) {

            throw new IllegalStateException(
                    "Customer token is required"
            );
        }

        return tokens.get(
                workerIndex % tokens.size()
        );
    }

    public void validateCredentials() {

        if (effectiveTokens().isEmpty()) {

            throw new IllegalStateException(
                    "At least one customer token is required"
            );
        }
    }

    private static String env(
            String key,
            String defaultValue
    ) {

        String value = System.getenv(key);

        return value == null
                ? defaultValue
                : value;
    }

    @Override
    public String toString() {

        return "LoadSimulationProperties["

                + "enabled=" + enabled

                + ", baseUri=" + baseUri

                + ", totalRequests=" + totalRequests

                + ", concurrentWorkers=" + concurrentWorkers

                + ", timeoutSeconds=" + timeoutSeconds

                + ", customerCount=" + customerCount()

                + ", multiCustomerMode="
                + isMultiCustomerMode()

                + ", customerToken=REDACTED"

                + ", customerTokens=REDACTED"

                + ", orderPayload=REDACTED"

                + "]";
    }
}