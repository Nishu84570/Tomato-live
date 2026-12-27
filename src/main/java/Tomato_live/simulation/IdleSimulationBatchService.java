package Tomato_live.simulation;

import Tomato_live.rider.RiderLocationService;
import Tomato_live.rider.dto.LocationRequest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Optimized processing for idle simulation heartbeats.
 * Active orders and pending offers retain the existing workflow.
 */
@Service
public class IdleSimulationBatchService {

    private final SimulatedRiderRepository repository;
    private final RiderLocationService locationService;
    private final SimulationProperties properties;

    public IdleSimulationBatchService(
            SimulatedRiderRepository repository,
            RiderLocationService locationService,
            SimulationProperties properties
    ) {
        this.repository = repository;
        this.locationService = locationService;
        this.properties = properties;
    }

    @Transactional
    public Set<UUID> processIdleTicks(List<UUID> riderIds) {

        if (!properties.isEnabled()
                || !properties.isIdleBatchEnabled()
                || riderIds.isEmpty()) {

            return Set.of();
        }

        Instant cutoff = Instant.now()
                .minusMillis(properties.getTickMillis());

        Map<UUID, LocationRequest> locations =
                new LinkedHashMap<>();

        for (var rider :
                repository.refreshIdleRiders(riderIds, cutoff)) {

            locations.put(
                    rider.riderId(),
                    new LocationRequest(
                            rider.lat(),
                            rider.lng()
                    )
            );
        }

        locationService.updateLocations(locations);

        return Set.copyOf(locations.keySet());
    }
    /**
     * Combined selection, profile validation and idle heartbeat refresh.
     * Transactional failure is handled by the scheduler's fallback.
     */
    @Transactional
    public SimulatedRiderRepository.IdleTickBatch
    processCombinedIdleTicks(int batchSize) {

        if (!properties.isEnabled()
                || !properties.isIdleBatchEnabled()) {

            throw new IllegalStateException(
                    "Combined idle simulation is disabled"
            );
        }

        Instant cutoff = Instant.now()
                .minusMillis(properties.getTickMillis());

        var result = repository.refreshIdleBatch(
                batchSize,
                cutoff
        );

        locationService.publishAuthorizedSimulationBatch(result);

        return result;
    }

}
