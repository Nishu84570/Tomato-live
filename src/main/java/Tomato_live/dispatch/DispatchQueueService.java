package Tomato_live.dispatch;

import org.springframework.data.domain.PageRequest;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DispatchQueueService {

    private final DispatchJobRepository dispatchJobRepository;

    public DispatchQueueService(

            DispatchJobRepository dispatchJobRepository

    ) {

        this.dispatchJobRepository =
                dispatchJobRepository;
    }


    // Create dispatch job in an existing transaction.
    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public void enqueue(UUID orderId) {

        if (orderId == null) {

            throw new IllegalArgumentException(
                    "Order ID is required"
            );
        }

        dispatchJobRepository.insertIfAbsent(

                orderId,

                Instant.now()
        );
    }


    // Fetch jobs for asynchronous workers.
    // Read-only ID polling does not require an explicit service transaction.
    public List<UUID> getDueOrderIds(int batchSize) {

        if (batchSize <= 0 || batchSize > 500) {

            throw new IllegalArgumentException(
                    "Batch size must be between 1 and 500"
            );
        }

        return dispatchJobRepository.findDueOrderIds(

                Instant.now(),

                PageRequest.of(0, batchSize)
        );
    }


    // Queue monitoring.
    @Transactional(readOnly = true)
    public long getPendingJobCount() {

        return dispatchJobRepository
                .countByCompletedAtIsNull();
    }
}