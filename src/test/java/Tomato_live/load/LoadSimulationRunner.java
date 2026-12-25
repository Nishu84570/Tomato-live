package Tomato_live.load;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class LoadSimulationRunner {

    private final LoadSimulationProperties properties;

    private final LoadSimulationClient client;

    public LoadSimulationRunner(
            LoadSimulationProperties properties
    ) {

        this.properties = properties;

        this.client = new LoadSimulationClient(
                properties
        );
    }

    public static void main(String[] args)
            throws Exception {

        LoadSimulationProperties properties =
                LoadSimulationProperties.fromEnvironment();

        if (!properties.enabled()) {

            System.out.println(
                    "Load simulation is disabled."
            );

            return;
        }

        properties.validateCredentials();

        printConfiguration(properties);

        LoadSimulationRunner runner =
                new LoadSimulationRunner(properties);

        LoadSimulationReport report = runner.run();

        report.print();

        validateReport(properties, report);

        System.out.println(
                "LOAD TEST PASSED"
        );
    }

    public LoadSimulationReport run()
            throws Exception {

        if (!properties.enabled()) {

            throw new IllegalStateException(
                    "Load testing is disabled"
            );
        }

        properties.validateCredentials();

        int workers = Math.min(

                properties.concurrentWorkers(),

                properties.totalRequests()
        );

        ExecutorService executor =
                Executors.newFixedThreadPool(workers);

        Queue<LoadSimulationClient.RequestResult> results =
                new ConcurrentLinkedQueue<>();

        CountDownLatch ready =
                new CountDownLatch(workers);

        CountDownLatch start =
                new CountDownLatch(1);

        List<Future<?>> futures =
                new ArrayList<>();

        try {

            for (int i = 0; i < workers; i++) {

                final int workerIndex = i;

                final int assignedRequests =
                        requestsForWorker(
                                properties.totalRequests(),
                                workers,
                                workerIndex
                        );

                futures.add(executor.submit(() -> {

                    ready.countDown();

                    start.await();

                    for (
                            int request = 0;

                            request < assignedRequests;

                            request++
                    ) {

                        if (Thread.currentThread()
                                .isInterrupted()) {

                            break;
                        }

                        LoadSimulationClient.RequestResult result =
                                client.executeRequest(
                                        workerIndex
                                );

                        results.add(result);
                    }

                    return null;
                }));
            }

            if (!ready.await(
                    10,
                    TimeUnit.SECONDS
            )) {

                throw new IllegalStateException(
                        "Workers failed to initialize"
                );
            }

            long startTime = System.nanoTime();

            start.countDown();

            long maximumDurationSeconds =

                    (
                            (properties.totalRequests()
                                    + workers - 1L)
                                    / workers
                    )

                    * properties.timeoutSeconds()

                    + 30;

            long deadline = System.nanoTime()

                    + TimeUnit.SECONDS.toNanos(
                            maximumDurationSeconds
                    );

            for (Future<?> future : futures) {

                long remaining =
                        deadline - System.nanoTime();

                future.get(

                        Math.max(1, remaining),

                        TimeUnit.NANOSECONDS
                );
            }

            double durationSeconds =

                    (System.nanoTime() - startTime)

                            / 1_000_000_000.0;

            return LoadSimulationReport.from(

                    properties.totalRequests(),

                    workers,

                    durationSeconds,

                    new ArrayList<>(results)
            );

        } finally {

            start.countDown();

            executor.shutdownNow();

            executor.awaitTermination(

                    10,

                    TimeUnit.SECONDS
            );
        }
    }

    static int requestsForWorker(

            int totalRequests,

            int workers,

            int workerIndex

    ) {

        if (totalRequests < 1
                || workers < 1
                || workerIndex < 0
                || workerIndex >= workers) {

            throw new IllegalArgumentException(
                    "Invalid worker configuration"
            );
        }

        int base = totalRequests / workers;

        int remainder = totalRequests % workers;

        return base + (
                workerIndex < remainder ? 1 : 0
        );
    }

    static void validateReport(

            LoadSimulationProperties properties,

            LoadSimulationReport report

    ) {

        if (report.completedRequests()
                != properties.totalRequests()) {

            throw new IllegalStateException(
                    "Load test has incomplete requests"
            );
        }

        if (report.failedRequests() != 0) {

            throw new IllegalStateException(
                    "Load test contains failed requests"
            );
        }

        int expectedStatus =

                properties.isOrderCreationMode()

                        ? 201

                        : 200;

        long expectedResponses =
                report.statusCodes().getOrDefault(

                        expectedStatus,

                        0L
                );

        if (expectedResponses
                != properties.totalRequests()) {

            throw new IllegalStateException(

                    "Expected HTTP " + expectedStatus

                            + " for all requests"
            );
        }
    }

    private static void printConfiguration(
            LoadSimulationProperties properties
    ) {

        System.out.println(
                "\n=========================================="
        );

        System.out.println(
                "       TOMATO AI LOAD CONFIGURATION"
        );

        System.out.println(
                "=========================================="
        );

        System.out.println(
                "Base URL       : " + properties.baseUri()
        );

        System.out.println(

                "Mode           : "

                        + (
                        properties.isOrderCreationMode()

                                ? "ORDER CREATION"

                                : "READ ONLY"
                )
        );

        System.out.println(

                "Customer mode  : "

                        + (
                        properties.isMultiCustomerMode()

                                ? "MULTI CUSTOMER"

                                : "SINGLE CUSTOMER"
                )
        );

        System.out.println(
                "Customers      : "
                        + properties.customerCount()
        );

        System.out.println(
                "Total requests : "
                        + properties.totalRequests()
        );

        System.out.println(
                "Workers        : "
                        + properties.concurrentWorkers()
        );

        System.out.println(
                "Timeout        : "
                        + properties.timeoutSeconds()
                        + " seconds"
        );

        System.out.println(
                "=========================================="
        );
    }
}