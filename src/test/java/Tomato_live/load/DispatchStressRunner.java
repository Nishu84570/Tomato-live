package Tomato_live.load;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import java.util.concurrent.atomic.AtomicBoolean;

public final class DispatchStressRunner {

    private final DispatchStressProperties properties;

    private final DispatchStressApiClient api;

    private final DispatchStressReport report;

    private final AtomicBoolean running =
            new AtomicBoolean(true);

    private final ConcurrentMap<UUID, Long> readyOrders =
            new ConcurrentHashMap<>();

    private final Set<UUID> deliveredOrders =
            ConcurrentHashMap.newKeySet();

    public DispatchStressRunner(
            DispatchStressProperties properties
    ) {

        this.properties = properties;

        this.api = new DispatchStressApiClient(properties);

        this.report = new DispatchStressReport(
                properties.orders()
        );
    }

    public static void main(String[] args)
            throws Exception {

        if (!Boolean.parseBoolean(

                System.getenv("DISPATCH_STRESS_ENABLED")
        )) {

            System.out.println(
                    "Dispatch stress testing is disabled."
            );

            return;
        }

        DispatchStressProperties properties =
                DispatchStressProperties.fromEnvironment();

        DispatchStressRunner runner =
                new DispatchStressRunner(properties);

        runner.run();
    }

    public void run() throws Exception {

        if (!properties.enabled()) {

            throw new IllegalStateException(
                    "Dispatch stress testing is disabled"
            );
        }

        printConfiguration();

        ExecutorService orderExecutor =
                Executors.newFixedThreadPool(
                        properties.workers()
                );

        ExecutorService riderExecutor =
                Executors.newFixedThreadPool(
                        properties.riders()
                );

        ScheduledExecutorService heartbeatExecutor =
                Executors.newScheduledThreadPool(
                        Math.min(properties.riders(), 20)
                );

        List<Future<?>> riderFutures =
                new ArrayList<>();

        long startedAt = 0;

        try {

            System.out.println(
                    "Creating dedicated evaluation actors..."
            );

            var actors = api.createActors();

            validateActorIds(actors);

            System.out.println(
                    "Customers created: "
                            + actors.customers().size()
            );

            System.out.println(
                    "Restaurants created: "
                            + actors.restaurants().size()
            );

            System.out.println(
                    "Riders created: "
                            + actors.riders().size()
            );

            System.out.println(

                    "STRESS_RIDER_IDS="

                            + String.join(

                            ",",

                            actors.riders()

                                    .stream()

                                    .map(actor ->
                                            actor.id().toString())

                                    .toList()
                    )
            );

            System.out.println(
                    "Initializing rider locations..."
            );

            List<Callable<Void>> initialPings =
                    new ArrayList<>();

            for (var rider : actors.riders()) {

                initialPings.add(() -> {

                    api.pingRider(rider);

                    report.recordHeartbeat();

                    return null;
                });
            }

            for (Future<Void> future :

                    orderExecutor.invokeAll(

                            initialPings,

                            120,

                            TimeUnit.SECONDS
                    )) {

                future.get();
            }

            // Heartbeat is independent of rider delivery work.
            for (int i = 0; i < actors.riders().size(); i++) {

                var rider = actors.riders().get(i);

                long initialDelayMillis =

                        (i * properties.heartbeatSeconds()
                                * 1000L)

                                / actors.riders().size();

                heartbeatExecutor.scheduleAtFixedRate(

                        () -> heartbeat(rider),

                        initialDelayMillis,

                        properties.heartbeatSeconds() * 1000L,

                        TimeUnit.MILLISECONDS
                );
            }

            startedAt = System.nanoTime();

            long deadline = startedAt

                    + TimeUnit.SECONDS.toNanos(
                            properties.timeoutSeconds()
                    );

            System.out.println(
                    "Starting rider workers..."
            );

            for (var rider : actors.riders()) {

                riderFutures.add(

                        riderExecutor.submit(

                                new DispatchStressRiderWorker(

                                        api,

                                        rider,

                                        readyOrders,

                                        deliveredOrders,

                                        report,

                                        running,

                                        deadline
                                )
                        )
                );
            }

            System.out.println(
                    "Creating, paying and preparing orders..."
            );

            List<Callable<Void>> orderTasks =
                    new ArrayList<>();

            for (int i = 0; i < properties.orders(); i++) {

                final int index = i;

                orderTasks.add(() -> {

                    if (!running.get()) {

                        throw new IllegalStateException(
                                "Stress test has stopped"
                        );
                    }

                    var customer = actors.customers().get(

                            index % actors.customers().size()
                    );

                    var restaurant = actors.restaurants().get(

                            index % actors.restaurants().size()
                    );

                    prepareOrder(customer, restaurant);

                    return null;
                });
            }

            long remaining = deadline - System.nanoTime();

            if (remaining <= 0) {

                throw new IllegalStateException(
                        "Stress test deadline exceeded"
                );
            }

            List<Future<Void>> orderFutures =
                    orderExecutor.invokeAll(

                            orderTasks,

                            remaining,

                            TimeUnit.NANOSECONDS
                    );

            for (Future<Void> future : orderFutures) {

                future.get();
            }

            System.out.println(
                    "All order preparation tasks completed."
            );

            System.out.println(
                    "Waiting for asynchronous delivery..."
            );

            long nextProgress = 0;

            while (running.get()

                    && deliveredOrders.size()
                    < properties.orders()

                    && System.nanoTime() < deadline) {

                if (System.nanoTime() >= nextProgress) {

                    report.printProgress();

                    nextProgress = System.nanoTime()

                            + TimeUnit.SECONDS.toNanos(5);
                }

                Thread.sleep(250);
            }

            if (deliveredOrders.size()
                    != properties.orders()) {

                throw new IllegalStateException(

                        "Incomplete dispatch stress test: "

                                + deliveredOrders.size()

                                + "/"

                                + properties.orders()

                                + " delivered"
                );
            }

        } catch (Exception exception) {

            report.recordFailure(

                    "Runner: "

                            + exception.getClass().getSimpleName()

                            + ": "

                            + exception.getMessage()
            );

            throw exception;

        } finally {

            running.set(false);

            shutdown(orderExecutor);

            shutdown(riderExecutor);

            shutdown(heartbeatExecutor);

            double duration = startedAt == 0

                    ? 0

                    : (System.nanoTime() - startedAt)
                    / 1_000_000_000.0;

            report.print(duration);
        }

        report.validate();

        System.out.println(
                "DISPATCH STRESS TEST PASSED"
        );
    }

    private void prepareOrder(

            DispatchStressApiClient.Actor customer,

            DispatchStressApiClient.Actor restaurant

    ) throws Exception {

        UUID orderId = api.createOrder(

                customer,

                restaurant
        );

        report.recordCreated(orderId);

        api.pay(orderId);

        report.recordPayment();

        var paidOrder = api.getOrder(
                orderId,
                customer
        );

        if (!"SUCCEEDED".equals(

                paidOrder.path("payment_status").asText()
        )) {

            throw new IllegalStateException(
                    "Payment was not persisted"
            );
        }

        api.updateStatus(

                orderId,

                "ACCEPTED",

                restaurant
        );

        report.recordRestaurantAcceptance();

        // Register before READY to avoid missing an
        // immediately generated asynchronous offer.
        readyOrders.put(

                orderId,

                System.nanoTime()
        );

        api.updateStatus(

                orderId,

                "READY",

                restaurant
        );

        report.recordReady();
    }

    private void heartbeat(
            DispatchStressApiClient.Actor rider
    ) {

        if (!running.get()) {

            return;
        }

        try {

            api.pingRider(rider);

            report.recordHeartbeat();

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

        } catch (Exception exception) {

            if (running.get()) {

                report.recordFailure(

                        "Heartbeat failed for rider "

                                + rider.id()

                                + ": "

                                + exception.getMessage()
                );

                running.set(false);
            }
        }
    }

    private void validateActorIds(
            DispatchStressApiClient.Actors actors
    ) {

        Set<UUID> ids =
                ConcurrentHashMap.newKeySet();

        for (var actor : actors.customers()) {

            if (!ids.add(actor.id())) {

                throw new IllegalStateException(
                        "Duplicate customer actor"
                );
            }
        }

        for (var actor : actors.restaurants()) {

            if (!ids.add(actor.id())) {

                throw new IllegalStateException(
                        "Duplicate restaurant actor"
                );
            }
        }

        for (var actor : actors.riders()) {

            if (!ids.add(actor.id())) {

                throw new IllegalStateException(
                        "Duplicate rider actor"
                );
            }
        }
    }

    private void shutdown(
            ExecutorService executor
    ) {

        executor.shutdownNow();

        try {

            if (!executor.awaitTermination(

                    20,

                    TimeUnit.SECONDS
            )) {

                report.recordFailure(
                        "Executor failed to terminate"
                );
            }

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            report.recordFailure(
                    "Executor shutdown interrupted"
            );
        }
    }

    private void printConfiguration() {

        System.out.println(
                "\n=========================================="
        );

        System.out.println(
                "    TOMATO AI DISPATCH STRESS CONFIG"
        );

        System.out.println(
                "=========================================="
        );

        System.out.println(
                "Run ID       : " + properties.runId()
        );

        System.out.println(
                "Orders       : " + properties.orders()
        );

        System.out.println(
                "Customers    : " + properties.customers()
        );

        System.out.println(
                "Restaurants  : " + properties.restaurants()
        );

        System.out.println(
                "Riders       : " + properties.riders()
        );

        System.out.println(
                "Capacity     : " + properties.riderCapacity()
        );

        System.out.println(
                "Workers      : " + properties.workers()
        );

        System.out.println(
                "Heartbeat    : "
                        + properties.heartbeatSeconds()
                        + " seconds"
        );

        System.out.println(
                "Timeout      : "
                        + properties.timeoutSeconds()
                        + " seconds"
        );

        System.out.println(

                "Test location: "

                        + properties.latitude()

                        + ", "

                        + properties.longitude()
        );

        System.out.println(
                "=========================================="
        );
    }
}