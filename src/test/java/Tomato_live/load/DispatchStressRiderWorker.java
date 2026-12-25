package Tomato_live.load;

import java.util.Set;
import java.util.UUID;

import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DispatchStressRiderWorker
        implements Runnable {

    private final DispatchStressApiClient api;

    private final DispatchStressApiClient.Actor rider;

    private final ConcurrentMap<UUID, Long> readyOrders;

    private final Set<UUID> deliveredOrders;

    private final DispatchStressReport report;

    private final AtomicBoolean running;

    private final long deadlineNanos;

    public DispatchStressRiderWorker(

            DispatchStressApiClient api,

            DispatchStressApiClient.Actor rider,

            ConcurrentMap<UUID, Long> readyOrders,

            Set<UUID> deliveredOrders,

            DispatchStressReport report,

            AtomicBoolean running,

            long deadlineNanos

    ) {

        this.api = api;

        this.rider = rider;

        this.readyOrders = readyOrders;

        this.deliveredOrders = deliveredOrders;

        this.report = report;

        this.running = running;

        this.deadlineNanos = deadlineNanos;
    }

    @Override
    public void run() {

        try {

            while (running.get()

                    && !Thread.currentThread().isInterrupted()

                    && System.nanoTime() < deadlineNanos) {

                processOffers();

                Thread.sleep(500);
            }

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

        } catch (Exception exception) {

            report.recordFailure(

                    "Rider " + rider.id()

                            + ": "

                            + exception.getClass().getSimpleName()

                            + ": "

                            + exception.getMessage()
            );

            running.set(false);
        }
    }

    private void processOffers() throws Exception {

        var offers = api.getOffers(rider);

        report.recordOfferPoll();

        for (var offer : offers) {

            if (!running.get()) {

                return;
            }

            UUID orderId = offer.orderId();

            // Never accept orders belonging to another test.
            if (!readyOrders.containsKey(orderId)) {

                report.recordForeignOffer();

                continue;
            }

            if (deliveredOrders.contains(orderId)) {

                continue;
            }

            boolean accepted = api.acceptOffer(
                    rider,
                    offer
            );

            if (!accepted) {

                report.recordOfferConflict();

                continue;
            }

            long acceptedAt = System.nanoTime();

            long readyAt = readyOrders.get(orderId);

            report.recordAssignment(

                    orderId,

                    rider.id(),

                    TimeUnit.NANOSECONDS.toMillis(

                            Math.max(0, acceptedAt - readyAt)
                    )
            );

            // Keep the assignment active briefly so that
            // concurrent rider capacity is exercised.
            Thread.sleep(1000);

            api.updateStatus(

                    orderId,

                    "PICKED_UP",

                    rider
            );

            report.recordPickup();

            Thread.sleep(1000);

            api.updateStatus(

                    orderId,

                    "DELIVERED",

                    rider
            );

            if (!deliveredOrders.add(orderId)) {

                throw new IllegalStateException(

                        "Duplicate delivery detected: "

                                + orderId
                );
            }

            report.recordDelivery(

                    orderId,

                    rider.id(),

                    TimeUnit.NANOSECONDS.toMillis(

                            System.nanoTime() - readyAt
                    )
            );

            // Capacity is one: finish the current order
            // before attempting another offer.
            return;
        }
    }
}