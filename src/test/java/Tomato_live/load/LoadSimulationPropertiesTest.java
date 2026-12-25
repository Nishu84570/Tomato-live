package Tomato_live.load;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoadSimulationPropertiesTest {

    @Test
    void shouldSupportSingleCustomerMode() {

        var properties = properties(
                "token-one",
                List.of()
        );

        assertEquals(
                1,
                properties.customerCount()
        );

        assertFalse(
                properties.isMultiCustomerMode()
        );

        assertEquals(
                "token-one",
                properties.tokenForWorker(0)
        );
    }

    @Test
    void shouldSupportMultipleCustomers() {

        var properties = properties(

                "",

                List.of(
                        "token-one",
                        "token-two",
                        "token-three"
                )
        );

        assertTrue(
                properties.isMultiCustomerMode()
        );

        assertEquals(
                3,
                properties.customerCount()
        );
    }

    @Test
    void shouldAssignTokensToWorkers() {

        var properties = properties(

                "",

                List.of(
                        "token-one",
                        "token-two"
                )
        );

        assertEquals(
                "token-one",
                properties.tokenForWorker(0)
        );

        assertEquals(
                "token-two",
                properties.tokenForWorker(1)
        );

        assertEquals(
                "token-one",
                properties.tokenForWorker(2)
        );
    }

    @Test
    void shouldPreferMultipleTokensOverLegacyToken() {

        var properties = properties(

                "legacy-token",

                List.of(
                        "new-token-one",
                        "new-token-two"
                )
        );

        assertEquals(
                "new-token-one",
                properties.tokenForWorker(0)
        );

        assertEquals(
                2,
                properties.customerCount()
        );
    }

    @Test
    void shouldRemoveDuplicateTokens() {

        var properties = properties(

                "",

                List.of(
                        "token-one",
                        "token-one",
                        "token-two"
                )
        );

        assertEquals(
                2,
                properties.customerCount()
        );
    }

    @Test
    void shouldRemoveBlankTokens() {

        var properties = properties(

                "",

                List.of(
                        "",
                        " ",
                        "token-one"
                )
        );

        assertEquals(
                1,
                properties.customerCount()
        );
    }

    @Test
    void shouldRejectMissingCredentials() {

        var properties = properties(
                "",
                List.of()
        );

        assertThrows(

                IllegalStateException.class,

                properties::validateCredentials
        );
    }

    @Test
    void shouldRejectNegativeWorkerIndex() {

        var properties = properties(
                "token-one",
                List.of()
        );

        assertThrows(

                IllegalArgumentException.class,

                () -> properties.tokenForWorker(-1)
        );
    }

    @Test
    void shouldRejectRemoteLoadTarget() {

        assertThrows(

                IllegalArgumentException.class,

                () -> new LoadSimulationProperties(

                        true,

                        URI.create(
                                "https://example.com"
                        ),

                        200,

                        20,

                        15,

                        "token",

                        "",

                        "/api/orders/history"
                )
        );
    }

    @Test
    void shouldRejectExcessiveWorkers() {

        assertThrows(

                IllegalArgumentException.class,

                () -> new LoadSimulationProperties(

                        true,

                        URI.create(
                                "http://localhost:8081"
                        ),

                        200,

                        101,

                        15,

                        "token",

                        "",

                        "/api/orders/history"
                )
        );
    }

    @Test
    void shouldRedactCredentials() {

        var properties = properties(

                "secret-legacy-token",

                List.of(
                        "secret-customer-one",
                        "secret-customer-two"
                )
        );

        String output = properties.toString();

        assertFalse(
                output.contains("secret-legacy-token")
        );

        assertFalse(
                output.contains("secret-customer-one")
        );

        assertFalse(
                output.contains("secret-customer-two")
        );

        assertTrue(
                output.contains("REDACTED")
        );
    }

    @Test
    void shouldDistributeRequestsEqually() {

        for (int worker = 0; worker < 20; worker++) {

            assertEquals(

                    10,

                    LoadSimulationRunner.requestsForWorker(

                            200,

                            20,

                            worker
                    )
            );
        }
    }

    @Test
    void shouldDistributeRemainingRequests() {

        assertEquals(

                4,

                LoadSimulationRunner.requestsForWorker(
                        10,
                        3,
                        0
                )
        );

        assertEquals(

                3,

                LoadSimulationRunner.requestsForWorker(
                        10,
                        3,
                        1
                )
        );

        assertEquals(

                3,

                LoadSimulationRunner.requestsForWorker(
                        10,
                        3,
                        2
                )
        );
    }

    @Test
    void shouldRejectIncompleteLoadReport() {

        var properties = properties(
                "token",
                List.of()
        );

        var report = LoadSimulationReport.from(

                200,

                20,

                1.0,

                List.of(
                        new LoadSimulationClient.RequestResult(
                                200,
                                10,
                                null
                        )
                )
        );

        assertThrows(

                IllegalStateException.class,

                () -> LoadSimulationRunner.validateReport(
                        properties,
                        report
                )
        );
    }

    @Test
    void shouldRejectUnexpectedSuccessStatus() {

        var properties = properties(
                "token",
                List.of()
        );

        var results = java.util.stream.IntStream

                .range(0, 200)

                .mapToObj(index ->

                        new LoadSimulationClient.RequestResult(
                                201,
                                10,
                                null
                        )
                )

                .toList();

        var report = LoadSimulationReport.from(

                200,

                20,

                1.0,

                results
        );

        assertThrows(

                IllegalStateException.class,

                () -> LoadSimulationRunner.validateReport(
                        properties,
                        report
                )
        );
    }

    @Test
    void shouldAcceptSuccessfulLoadReport() {

        var properties = properties(
                "token",
                List.of()
        );

        var results = java.util.stream.IntStream

                .range(0, 200)

                .mapToObj(index ->

                        new LoadSimulationClient.RequestResult(
                                200,
                                10,
                                null
                        )
                )

                .toList();

        var report = LoadSimulationReport.from(

                200,

                20,

                1.0,

                results
        );

        assertDoesNotThrow(

                () -> LoadSimulationRunner.validateReport(
                        properties,
                        report
                )
        );
    }

    private LoadSimulationProperties properties(

            String legacyToken,

            List<String> tokens

    ) {

        return new LoadSimulationProperties(

                true,

                URI.create(
                        "http://localhost:8081"
                ),

                200,

                20,

                15,

                legacyToken,

                "",

                "/api/orders/history",

                tokens
        );
    }
}