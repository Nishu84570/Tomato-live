package Tomato_live.load;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoadSimulationReportTest {

    @Test
    void shouldCalculateSuccessfulRequests() {

        var report = LoadSimulationReport.from(
                3,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(201, 120),
                        result(500, 150)
                )
        );

        assertEquals(
                2,
                report.successfulRequests()
        );

        assertEquals(
                1,
                report.failedRequests()
        );

        assertEquals(
                3,
                report.completedRequests()
        );
    }

    @Test
    void shouldCalculateThroughput() {

        var report = LoadSimulationReport.from(
                4,
                2,
                2.0,
                List.of(
                        result(200, 100),
                        result(200, 100),
                        result(200, 100),
                        result(200, 100)
                )
        );

        assertEquals(
                2.0,
                report.requestsPerSecond(),
                0.0001
        );
    }

    @Test
    void shouldCalculateSuccessPercentage() {

        var report = LoadSimulationReport.from(
                4,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(201, 100),
                        result(200, 100),
                        result(500, 100)
                )
        );

        assertEquals(
                75.0,
                report.successPercentage(),
                0.0001
        );
    }

    @Test
    void shouldCalculateAverageLatency() {

        var report = LoadSimulationReport.from(
                3,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(200, 200),
                        result(200, 300)
                )
        );

        assertEquals(
                200.0,
                report.averageLatencyMillis(),
                0.0001
        );
    }

    @Test
    void shouldCalculatePercentiles() {

        var results = java.util.stream.IntStream
                .rangeClosed(1, 100)
                .mapToObj(
                        latency -> result(200, latency)
                )
                .toList();

        var report = LoadSimulationReport.from(
                100,
                10,
                2.0,
                results
        );

        assertEquals(
                50.0,
                report.p50LatencyMillis(),
                0.0001
        );

        assertEquals(
                95.0,
                report.p95LatencyMillis(),
                0.0001
        );

        assertEquals(
                99.0,
                report.p99LatencyMillis(),
                0.0001
        );

        assertEquals(
                100.0,
                report.maximumLatencyMillis(),
                0.0001
        );
    }

    @Test
    void shouldCountRateLimitedRequests() {

        var report = LoadSimulationReport.from(
                3,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(429, 50),
                        result(429, 60)
                )
        );

        assertEquals(
                2,
                report.rateLimitedRequests()
        );

        assertEquals(
                2,
                report.failedRequests()
        );
    }

    @Test
    void shouldCountServerErrors() {

        var report = LoadSimulationReport.from(
                3,
                2,
                1.0,
                List.of(
                        result(500, 100),
                        result(503, 100),
                        result(400, 100)
                )
        );

        assertEquals(
                2,
                report.serverErrors()
        );
    }

    @Test
    void shouldCountTransportFailures() {

        var report = LoadSimulationReport.from(
                2,
                2,
                1.0,
                List.of(
                        new LoadSimulationClient.RequestResult(
                                0,
                                1000,
                                "TIMEOUT"
                        ),
                        result(200, 100)
                )
        );

        assertEquals(
                1,
                report.transportFailures()
        );

        assertEquals(
                1,
                report.successfulRequests()
        );
    }

    @Test
    void shouldHandleEmptyResults() {

        var report = LoadSimulationReport.from(
                10,
                2,
                0,
                List.of()
        );

        assertEquals(
                0,
                report.completedRequests()
        );

        assertEquals(
                0.0,
                report.requestsPerSecond()
        );

        assertEquals(
                0.0,
                report.successPercentage()
        );

        assertEquals(
                0.0,
                report.p99LatencyMillis()
        );
    }

    @Test
    void shouldCalculateStatusCodeDistribution() {

        var report = LoadSimulationReport.from(
                4,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(200, 120),
                        result(429, 50),
                        result(500, 150)
                )
        );

        assertEquals(
                2L,
                report.statusCodes().get(200)
        );

        assertEquals(
                1L,
                report.statusCodes().get(429)
        );

        assertEquals(
                1L,
                report.statusCodes().get(500)
        );
    }

    @Test
    void shouldReportIncompleteRequests() {

        var report = LoadSimulationReport.from(
                10,
                2,
                1.0,
                List.of(
                        result(200, 100),
                        result(200, 100)
                )
        );

        assertEquals(
                8,
                report.requestedRequests()
                        - report.completedRequests()
        );
    }

    private LoadSimulationClient.RequestResult result(
            int status,
            double latency
    ) {

        return new LoadSimulationClient.RequestResult(
                status,
                latency,
                null
        );
    }
}