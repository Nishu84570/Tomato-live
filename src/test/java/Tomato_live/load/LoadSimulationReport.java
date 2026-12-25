package Tomato_live.load;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public record LoadSimulationReport(

        int requestedRequests,

        int completedRequests,

        int concurrentWorkers,

        long successfulRequests,

        long failedRequests,

        long rateLimitedRequests,

        long serverErrors,

        long transportFailures,

        double durationSeconds,

        double requestsPerSecond,

        double successPercentage,

        double averageLatencyMillis,

        double p50LatencyMillis,

        double p95LatencyMillis,

        double p99LatencyMillis,

        double maximumLatencyMillis,

        Map<Integer, Long> statusCodes

) {

    public static LoadSimulationReport from(

            int requestedRequests,

            int workers,

            double durationSeconds,

            List<LoadSimulationClient.RequestResult> results

    ) {

        int completed = results.size();

        long successful = results.stream()

                .filter(
                        LoadSimulationClient.RequestResult
                                ::successful
                )

                .count();

        long rateLimited = results.stream()

                .filter(
                        LoadSimulationClient.RequestResult
                                ::rateLimited
                )

                .count();

        long serverErrors = results.stream()

                .filter(
                        LoadSimulationClient.RequestResult
                                ::serverError
                )

                .count();

        long transportFailures = results.stream()

                .filter(
                        LoadSimulationClient.RequestResult
                                ::transportFailure
                )

                .count();

        List<Double> latencies = results.stream()

                .map(
                        LoadSimulationClient.RequestResult
                                ::latencyMillis
                )

                .sorted()

                .toList();

        double averageLatency = latencies.stream()

                .mapToDouble(Double::doubleValue)

                .average()

                .orElse(0);

        double maximumLatency = latencies.isEmpty()

                ? 0

                : latencies.get(latencies.size() - 1);

        double throughput = durationSeconds > 0

                ? completed / durationSeconds

                : 0;

        double successPercentage = completed > 0

                ? successful * 100.0 / completed

                : 0;

        Map<Integer, Long> statusCodes =
                new TreeMap<>();

        for (
                LoadSimulationClient.RequestResult result
                : results
        ) {

            statusCodes.merge(

                    result.statusCode(),

                    1L,

                    Long::sum
            );
        }

        return new LoadSimulationReport(

                requestedRequests,

                completed,

                workers,

                successful,

                completed - successful,

                rateLimited,

                serverErrors,

                transportFailures,

                durationSeconds,

                throughput,

                successPercentage,

                averageLatency,

                percentile(latencies, 0.50),

                percentile(latencies, 0.95),

                percentile(latencies, 0.99),

                maximumLatency,

                Collections.unmodifiableMap(statusCodes)
        );
    }

    private static double percentile(

            List<Double> sortedValues,

            double percentile

    ) {

        if (sortedValues.isEmpty()) {

            return 0;
        }

        int index =

                (int) Math.ceil(
                        percentile * sortedValues.size()
                ) - 1;

        index = Math.max(

                0,

                Math.min(
                        index,
                        sortedValues.size() - 1
                )
        );

        return sortedValues.get(index);
    }

    public void print() {

        System.out.println(
                "\n=========================================="
        );

        System.out.println(
                "        TOMATO AI LOAD TEST REPORT"
        );

        System.out.println(
                "=========================================="
        );

        System.out.println(
                "Requested requests : " + requestedRequests
        );

        System.out.println(
                "Completed requests : " + completedRequests
        );

        System.out.println(
                "Uncompleted        : "
                        + (requestedRequests - completedRequests)
        );

        System.out.println(
                "Concurrent workers : " + concurrentWorkers
        );

        System.out.println(
                "Successful         : " + successfulRequests
        );

        System.out.println(
                "Failed             : " + failedRequests
        );

        System.out.println(
                "Rate limited       : " + rateLimitedRequests
        );

        System.out.println(
                "Server errors      : " + serverErrors
        );

        System.out.println(
                "Transport failures : " + transportFailures
        );

        System.out.printf(
                "Duration           : %.2f seconds%n",
                durationSeconds
        );

        System.out.printf(
                "Throughput         : %.2f requests/sec%n",
                requestsPerSecond
        );

        System.out.printf(
                "Success rate       : %.2f%%%n",
                successPercentage
        );

        System.out.printf(
                "Average latency    : %.2f ms%n",
                averageLatencyMillis
        );

        System.out.printf(
                "P50 latency        : %.2f ms%n",
                p50LatencyMillis
        );

        System.out.printf(
                "P95 latency        : %.2f ms%n",
                p95LatencyMillis
        );

        System.out.printf(
                "P99 latency        : %.2f ms%n",
                p99LatencyMillis
        );

        System.out.printf(
                "Maximum latency    : %.2f ms%n",
                maximumLatencyMillis
        );

        System.out.println(
                "------------------------------------------"
        );

        System.out.println("HTTP STATUS DISTRIBUTION");

        statusCodes.forEach((code, count) -> {

            String label = code == 0

                    ? "NETWORK FAILURE"

                    : "HTTP " + code;

            System.out.println(
                    label + " : " + count
            );
        });

        System.out.println(
                "=========================================="
        );
    }
}