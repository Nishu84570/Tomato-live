package Tomato_live.simulation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import java.util.concurrent.atomic.AtomicBoolean;


@Component
public class DeliverySimulationScheduler {

    private static final Logger log =

            LoggerFactory.getLogger(

                    DeliverySimulationScheduler.class
            );


    private final SimulationProperties properties;

    private final SimulatedRiderRepository repository;

    private final AutonomousRiderService riderService;

    private final IdleSimulationBatchService idleBatchService;


    private final AtomicBoolean running =

            new AtomicBoolean(false);


    private final AtomicBoolean integrationWarningLogged =

            new AtomicBoolean(false);


    public DeliverySimulationScheduler(

            SimulationProperties properties,

            SimulatedRiderRepository repository,

            AutonomousRiderService riderService,

            IdleSimulationBatchService idleBatchService

    ) {

        this.properties = properties;

        this.repository = repository;

        this.riderService = riderService;
        this.idleBatchService = idleBatchService;
    }


    // =====================================================
    // PERIODIC SIMULATION TICK
    // =====================================================

    @Scheduled(

            fixedDelayString =

                    "${tomato.simulation.tick-millis:5000}"
    )
    public void runSimulation() {

        if (!properties.isEnabled()) {

            return;
        }


        if (!riderService.isIntegrationReady()) {

            if (integrationWarningLogged.compareAndSet(

                    false,

                    true
            )) {

                log.warn(

                        "Simulation enabled but gateway integration is unavailable"
                );
            }

            return;
        }


        // Prevent overlapping scheduler executions
        // inside the same application instance.

        if (!running.compareAndSet(false, true)) {

            return;
        }


        try {

            processRiders();

        } catch (Exception exception) {

            log.error(

                    "Delivery simulation scheduler failed",

                    exception
            );

        } finally {

            running.set(false);
        }
    }


    // =====================================================
    // PROCESS SIMULATED RIDERS
    // =====================================================

    private void processRiders() {

        int batchSize = Math.max(

                1,

                Math.min(

                        500,

                        properties.getBatchSize()
                )
        );


        List<UUID> riderIds = null;
        Set<UUID> processedIdle = Set.of();

        if (properties.isIdleBatchEnabled()
                && properties.isIdleSingleQueryEnabled()) {

            try {
                var result =
                        idleBatchService.processCombinedIdleTicks(
                                batchSize
                        );

                Set<UUID> refreshed = result.heartbeats()
                        .stream()
                        .map(heartbeat -> heartbeat.riderId())
                        .collect(
                                java.util.stream.Collectors
                                        .toUnmodifiableSet()
                        );

                riderIds = result.riderIds();
                processedIdle = refreshed;

            } catch (Exception exception) {

                riderIds = null;
                processedIdle = Set.of();

                log.warn(
                        "Combined idle batch failed; using phase-1 batch",
                        exception
                );
            }
        }

        if (riderIds == null) {

            riderIds = repository.findEnabledRiderIds(
                    batchSize
            );

            if (properties.isIdleBatchEnabled()
                    && !riderIds.isEmpty()) {

                try {
                    processedIdle =
                            idleBatchService.processIdleTicks(
                                    riderIds
                            );

                } catch (Exception exception) {

                    log.warn(
                            "Idle simulation batch failed; using individual ticks",
                            exception
                    );
                }
            }
        }

        for (UUID riderId : riderIds) {

            if (processedIdle.contains(riderId)) {
                continue;
            }

            try {

                riderService.processTick(riderId);

            } catch (Exception exception) {

                // One rider failure must not stop
                // processing other simulated riders.

                log.error(

                        "Simulation failed for rider {}",

                        riderId,

                        exception
                );
            }
        }
    }
}