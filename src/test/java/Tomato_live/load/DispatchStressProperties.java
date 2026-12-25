package Tomato_live.load;

import java.net.URI;
import java.util.concurrent.ThreadLocalRandom;

public record DispatchStressProperties(

        boolean enabled,
        URI baseUri,
        int orders,
        int riders,
        int customers,
        int restaurants,
        int workers,
        int riderCapacity,
        int heartbeatSeconds,
        int timeoutSeconds,
        int requestTimeoutSeconds,
        double latitude,
        double longitude,
        String webhookSecret,
        String runId

) {

    public DispatchStressProperties {

        if (baseUri == null
                || !"http".equalsIgnoreCase(baseUri.getScheme())
                || !("localhost".equals(baseUri.getHost())
                || "127.0.0.1".equals(baseUri.getHost()))
                || baseUri.getPort() != 8081
                || baseUri.getUserInfo() != null
                || baseUri.getQuery() != null
                || baseUri.getFragment() != null) {

            throw new IllegalArgumentException(
                    "Dispatch stress testing requires localhost:8081"
            );
        }

        validateRange("Orders", orders, 1, 1000);
        validateRange("Riders", riders, 1, 200);
        validateRange("Customers", customers, 1, 100);
        validateRange("Restaurants", restaurants, 1, 20);
        validateRange("Workers", workers, 1, 100);

        validateRange(
                "Rider capacity",
                riderCapacity,
                1,
                1
        );

        validateRange(
                "Heartbeat interval",
                heartbeatSeconds,
                1,
                5
        );

        validateRange(
                "Dispatch timeout",
                timeoutSeconds,
                60,
                1800
        );

        validateRange(
                "Request timeout",
                requestTimeoutSeconds,
                1,
                60
        );

        if (!Double.isFinite(latitude)
                || latitude < -80
                || latitude > 80
                || !Double.isFinite(longitude)
                || longitude < -179
                || longitude > 179) {

            throw new IllegalArgumentException(
                    "Invalid test coordinates"
            );
        }

        if (webhookSecret == null
                || webhookSecret.isBlank()) {

            throw new IllegalArgumentException(
                    "Payment webhook secret is required"
            );
        }

        if (runId == null
                || !runId.matches("[a-zA-Z0-9-]{1,64}")) {

            throw new IllegalArgumentException(
                    "Invalid stress test run ID"
            );
        }
    }

    public static DispatchStressProperties fromEnvironment() {

        ThreadLocalRandom random =
                ThreadLocalRandom.current();

        double defaultLatitude =
                10 + random.nextInt(40) * 0.5;

        double defaultLongitude =
                66 + random.nextInt(55) * 0.5;

        return new DispatchStressProperties(

                Boolean.parseBoolean(
                        env("DISPATCH_STRESS_ENABLED", "false")
                ),

                URI.create(
                        env(
                                "DISPATCH_STRESS_BASE_URL",
                                "http://localhost:8081"
                        )
                ),

                integer("DISPATCH_STRESS_ORDERS", 200),

                integer("DISPATCH_STRESS_RIDERS", 100),

                integer("DISPATCH_STRESS_CUSTOMERS", 20),

                integer("DISPATCH_STRESS_RESTAURANTS", 5),

                integer("DISPATCH_STRESS_WORKERS", 20),

                1,

                5,

                integer("DISPATCH_STRESS_TIMEOUT", 600),

                integer("DISPATCH_STRESS_REQUEST_TIMEOUT", 15),

                Double.parseDouble(
                        env(
                                "DISPATCH_STRESS_LAT",
                                Double.toString(defaultLatitude)
                        )
                ),

                Double.parseDouble(
                        env(
                                "DISPATCH_STRESS_LNG",
                                Double.toString(defaultLongitude)
                        )
                ),

                env(
                        "PAYMENT_WEBHOOK_SECRET",
                        "whsec_aiopen_r2_test"
                ),

                env(
                        "DISPATCH_STRESS_RUN_ID",
                        java.util.UUID.randomUUID().toString()
                )
        );
    }

    private static void validateRange(

            String name,
            int value,
            int minimum,
            int maximum

    ) {

        if (value < minimum || value > maximum) {

            throw new IllegalArgumentException(

                    name + " must be between "

                            + minimum + " and " + maximum
            );
        }
    }

    private static int integer(
            String key,
            int defaultValue
    ) {

        return Integer.parseInt(
                env(key, Integer.toString(defaultValue))
        );
    }

    private static String env(
            String key,
            String defaultValue
    ) {

        String value = System.getenv(key);

        return value == null || value.isBlank()

                ? defaultValue

                : value;
    }

    public String orderDescription() {

        return "dispatch-stress-" + runId;
    }

    @Override
    public String toString() {

        return "DispatchStressProperties["

                + "orders=" + orders

                + ", riders=" + riders

                + ", customers=" + customers

                + ", restaurants=" + restaurants

                + ", workers=" + workers

                + ", capacity=" + riderCapacity

                + ", latitude=" + latitude

                + ", longitude=" + longitude

                + ", runId=" + runId

                + ", webhookSecret=REDACTED]";
    }
}