package Tomato_live.load;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;

import java.util.concurrent.atomic.AtomicInteger;

public final class DispatchStressReport {

    private final int expectedOrders;

    private final Set<UUID> createdOrders =
            ConcurrentHashMap.newKeySet();

    private final Set<UUID> deliveredOrders =
            ConcurrentHashMap.newKeySet();

    private final ConcurrentMap<UUID, UUID> assignments =
            new ConcurrentHashMap<>();

    private final ConcurrentMap<UUID, UUID> activeRiders =
            new ConcurrentHashMap<>();

    private final Set<UUID> usedRiders =
            ConcurrentHashMap.newKeySet();

    private final ConcurrentMap<UUID, AtomicInteger>
            deliveriesPerRider = new ConcurrentHashMap<>();

    private final AtomicInteger payments =
            new AtomicInteger();

    private final AtomicInteger restaurantAcceptances =
            new AtomicInteger();

    private final AtomicInteger ready =
            new AtomicInteger();

    private final AtomicInteger pickups =
            new AtomicInteger();

    private final AtomicInteger heartbeats =
            new AtomicInteger();

    private final AtomicInteger offerPolls =
            new AtomicInteger();

    private final AtomicInteger offerConflicts =
            new AtomicInteger();

    private final AtomicInteger foreignOffers =
            new AtomicInteger();

    private final AtomicInteger duplicateAssignments =
            new AtomicInteger();

    private final AtomicInteger capacityViolations =
            new AtomicInteger();

    private final AtomicInteger peakActiveAssignments =
            new AtomicInteger();

    private final AtomicInteger activeAssignmentCount =
            new AtomicInteger();

    private final ConcurrentLinkedQueue<Long>
            assignmentLatencies =
            new ConcurrentLinkedQueue<>();

    private final ConcurrentLinkedQueue<Long>
            deliveryLatencies =
            new ConcurrentLinkedQueue<>();

    private final ConcurrentLinkedQueue<String> failures =
            new ConcurrentLinkedQueue<>();

    public DispatchStressReport(
            int expectedOrders
    ) {

        if (expectedOrders < 1) {

            throw new IllegalArgumentException(
                    "Expected orders must be positive"
            );
        }

        this.expectedOrders = expectedOrders;
    }

    public void recordCreated(UUID orderId) {

        if (!createdOrders.add(orderId)) {

            recordFailure(
                    "Duplicate created order: " + orderId
            );

            throw new IllegalStateException(
                    "Duplicate created order"
            );
        }
    }

    public void recordPayment() {

        payments.incrementAndGet();
    }

    public void recordRestaurantAcceptance() {

        restaurantAcceptances.incrementAndGet();
    }

    public void recordReady() {

        ready.incrementAndGet();
    }

    public void recordPickup() {

        pickups.incrementAndGet();
    }

    public void recordHeartbeat() {

        heartbeats.incrementAndGet();
    }

    public void recordOfferPoll() {

        offerPolls.incrementAndGet();
    }

    public void recordOfferConflict() {

        offerConflicts.incrementAndGet();
    }

    public void recordForeignOffer() {

        foreignOffers.incrementAndGet();
    }

    public void recordAssignment(

            UUID orderId,
            UUID riderId,
            long latencyMillis

    ) {

        UUID existingRider = assignments.putIfAbsent(

                orderId,

                riderId
        );

        if (existingRider != null) {

            duplicateAssignments.incrementAndGet();

            recordFailure(

                    "Duplicate assignment for order "

                            + orderId
            );

            throw new IllegalStateException(
                    "Duplicate rider assignment"
            );
        }

        UUID existingOrder = activeRiders.putIfAbsent(

                riderId,

                orderId
        );

        if (existingOrder != null) {

            capacityViolations.incrementAndGet();

            recordFailure(

                    "Rider capacity exceeded: "

                            + riderId
            );

            throw new IllegalStateException(
                    "Rider capacity violation"
            );
        }

        usedRiders.add(riderId);

        int active = activeAssignmentCount.incrementAndGet();

        peakActiveAssignments.accumulateAndGet(

                active,

                Math::max
        );

        assignmentLatencies.add(latencyMillis);
    }

    public void recordDelivery(

            UUID orderId,
            UUID riderId,
            long latencyMillis

    ) {

        if (!riderId.equals(assignments.get(orderId))) {

            recordFailure(
                    "Delivery rider does not match assignment"
            );

            throw new IllegalStateException(
                    "Invalid delivery rider"
            );
        }

        if (!activeRiders.remove(riderId, orderId)) {

            recordFailure(
                    "Delivery has no matching active assignment"
            );

            throw new IllegalStateException(
                    "Invalid active assignment"
            );
        }

        activeAssignmentCount.decrementAndGet();

        if (!deliveredOrders.add(orderId)) {

            recordFailure(
                    "Duplicate delivery: " + orderId
            );

            throw new IllegalStateException(
                    "Duplicate delivery"
            );
        }

        deliveriesPerRider.computeIfAbsent(

                riderId,

                ignored -> new AtomicInteger()

        ).incrementAndGet();

        deliveryLatencies.add(latencyMillis);
    }

    public void recordFailure(String message) {

        failures.add(message);
    }

    public void printProgress() {

        System.out.printf(

                Locale.ROOT,

                "[PROGRESS] Created=%d Paid=%d Ready=%d "
                        + "Assigned=%d Delivered=%d/%d "
                        + "Active=%d Failures=%d%n",

                createdOrders.size(),

                payments.get(),

                ready.get(),

                assignments.size(),

                deliveredOrders.size(),

                expectedOrders,

                activeAssignmentCount.get(),

                failures.size()
        );
    }

    public void print(double durationSeconds) {

        System.out.println(
                "\n=========================================="
        );

        System.out.println(
                "     TOMATO AI DISPATCH STRESS REPORT"
        );

        System.out.println(
                "=========================================="
        );

        printMetric(
                "Requested orders",
                expectedOrders
        );

        printMetric(
                "Created orders",
                createdOrders.size()
        );

        printMetric(
                "Successful payments",
                payments.get()
        );

        printMetric(
                "Restaurant acceptances",
                restaurantAcceptances.get()
        );

        printMetric(
                "READY orders",
                ready.get()
        );

        printMetric(
                "Accepted assignments",
                assignments.size()
        );

        printMetric(
                "Picked up orders",
                pickups.get()
        );

        printMetric(
                "Delivered orders",
                deliveredOrders.size()
        );

        printMetric(
                "Uncompleted orders",
                expectedOrders - deliveredOrders.size()
        );

        printMetric(
                "Unique riders used",
                usedRiders.size()
        );

        long reusedRiders = deliveriesPerRider.values()

                .stream()

                .filter(value -> value.get() > 1)

                .count();

        printMetric(
                "Riders reused",
                reusedRiders
        );

        printMetric(
                "Peak observed assignments",
                peakActiveAssignments.get()
        );

        printMetric(
                "Remaining active assignments",
                activeAssignmentCount.get()
        );

        printMetric(
                "Duplicate assignments",
                duplicateAssignments.get()
        );

        printMetric(
                "Observed capacity violations",
                capacityViolations.get()
        );

        printMetric(
                "Successful heartbeats",
                heartbeats.get()
        );

        printMetric(
                "Offer polls",
                offerPolls.get()
        );

        printMetric(
                "Offer conflicts",
                offerConflicts.get()
        );

        printMetric(
                "Foreign offers ignored",
                foreignOffers.get()
        );

        printMetric(
                "Failures",
                failures.size()
        );

        System.out.printf(

                Locale.ROOT,

                "%-32s : %.2f seconds%n",

                "Duration",

                durationSeconds
        );

        double throughput = durationSeconds > 0

                ? deliveredOrders.size() / durationSeconds

                : 0;

        System.out.printf(

                Locale.ROOT,

                "%-32s : %.2f orders/sec%n",

                "Delivery throughput",

                throughput
        );

        System.out.printf(

                Locale.ROOT,

                "%-32s : %.2f%%%n",

                "Delivery success rate",

                deliveredOrders.size() * 100.0
                        / expectedOrders
        );

        System.out.println(
                "------------------------------------------"
        );

        printLatency(
                "READY request to assignment",
                assignmentLatencies
        );

        printLatency(
                "READY request to delivery",
                deliveryLatencies
        );

        if (!failures.isEmpty()) {

            System.out.println(
                    "------------------------------------------"
            );

            System.out.println(
                    "FAILURE DETAILS"
            );

            failures.stream()

                    .limit(20)

                    .forEach(System.out::println);
        }

        System.out.println(
                "=========================================="
        );
    }

    private void printLatency(

            String label,

            ConcurrentLinkedQueue<Long> values

    ) {

        List<Long> sorted =
                new ArrayList<>(values);

        Collections.sort(sorted);

        double average = sorted.stream()

                .mapToLong(Long::longValue)

                .average()

                .orElse(0);

        System.out.println(label);

        System.out.printf(

                Locale.ROOT,

                "  Average : %.2f ms%n",

                average
        );

        printMetric(
                "  P50 (ms)",
                percentile(sorted, 0.50)
        );

        printMetric(
                "  P95 (ms)",
                percentile(sorted, 0.95)
        );

        printMetric(
                "  P99 (ms)",
                percentile(sorted, 0.99)
        );

        printMetric(

                "  Maximum (ms)",

                sorted.isEmpty()

                        ? 0

                        : sorted.get(sorted.size() - 1)
        );
    }

    private long percentile(

            List<Long> sorted,
            double percentile

    ) {

        if (sorted.isEmpty()) {

            return 0;
        }

        int index = (int) Math.ceil(

                percentile * sorted.size()

        ) - 1;

        return sorted.get(

                Math.max(

                        0,

                        Math.min(index, sorted.size() - 1)
                )
        );
    }

    private void printMetric(

            String label,
            long value

    ) {

        System.out.printf(

                Locale.ROOT,

                "%-32s : %d%n",

                label,

                value
        );
    }

    public void validate() {

        requireEqual(

                expectedOrders,

                createdOrders.size(),

                "Created orders"
        );

        requireEqual(

                expectedOrders,

                payments.get(),

                "Successful payments"
        );

        requireEqual(

                expectedOrders,

                restaurantAcceptances.get(),

                "Restaurant acceptances"
        );

        requireEqual(

                expectedOrders,

                ready.get(),

                "READY orders"
        );

        requireEqual(

                expectedOrders,

                assignments.size(),

                "Accepted assignments"
        );

        requireEqual(

                expectedOrders,

                pickups.get(),

                "Picked up orders"
        );

        requireEqual(

                expectedOrders,

                deliveredOrders.size(),

                "Delivered orders"
        );

        requireEqual(

                0,

                duplicateAssignments.get(),

                "Duplicate assignments"
        );

        requireEqual(

                0,

                capacityViolations.get(),

                "Observed capacity violations"
        );

        requireEqual(

                0,

                activeRiders.size(),

                "Remaining active riders"
        );

        requireEqual(

                0,

                activeAssignmentCount.get(),

                "Remaining active assignments"
        );

        requireEqual(

                0,

                foreignOffers.get(),

                "Foreign offers"
        );

        requireEqual(

                0,

                failures.size(),

                "Stress test failures"
        );
    }

    private void requireEqual(

            long expected,
            long actual,
            String label

    ) {

        if (expected != actual) {

            throw new IllegalStateException(

                    label

                            + ": expected "

                            + expected

                            + ", actual "

                            + actual
            );
        }
    }
}