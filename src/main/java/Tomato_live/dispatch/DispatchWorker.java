package Tomato_live.dispatch;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class DispatchWorker {

    private static final Logger log =
            LoggerFactory.getLogger(
                    DispatchWorker.class
            );

    private static final int BATCH_SIZE = 64;

    private static final int WORKER_THREADS = 4;

    private final DispatchQueueService queueService;

    private final DispatchEngine dispatchEngine;


    // Fixed-size worker thread pool.

    private final ExecutorService executor =

            Executors.newFixedThreadPool(

                    WORKER_THREADS,

                    Thread.ofPlatform()

                            .name("tomato-dispatch-", 0)

                            .factory()
            );


    public DispatchWorker(

            DispatchQueueService queueService,

            DispatchEngine dispatchEngine

    ) {

        this.queueService = queueService;

        this.dispatchEngine = dispatchEngine;
    }


    // Poll the durable queue every 500 milliseconds.

    @Scheduled(
            fixedDelayString =
                    "${tomato.dispatch.poll-interval-ms:500}"
    )
    public void processQueue() {

        List<UUID> dueOrders;

        try {

            dueOrders = queueService.getDueOrderIds(
                    BATCH_SIZE
            );

        } catch (Exception exception) {

            log.error(

                    "Unable to fetch dispatch jobs",

                    exception
            );

            return;
        }

        if (dueOrders.isEmpty()) {

            return;
        }


        // Process orders in parallel.

        List<CompletableFuture<Void>> tasks =

                dueOrders.stream()

                        .map(orderId ->

                                CompletableFuture.runAsync(

                                        () -> processSafely(orderId),

                                        executor
                                )
                        )

                        .toList();


        // Wait before polling another batch.
        // Prevent unlimited task accumulation.

        CompletableFuture.allOf(

                tasks.toArray(
                        new CompletableFuture<?>[0]
                )

        ).join();
    }


    private void processSafely(UUID orderId) {

        try {

            dispatchEngine.processOrder(orderId);

        } catch (Exception exception) {

            log.error(

                    "Dispatch processing failed for order {}",

                    orderId,

                    exception
            );

            try {

                dispatchEngine.retryAfterFailure(orderId);

            } catch (Exception retryException) {

                log.error(

                        "Unable to reschedule order {}",

                        orderId,

                        retryException
                );
            }
        }
    }


    // Graceful executor shutdown.

    @PreDestroy
    public void shutdown() {

        executor.shutdown();
    }
}