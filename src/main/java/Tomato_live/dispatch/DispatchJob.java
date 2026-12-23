package Tomato_live.dispatch;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "dispatch_jobs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DispatchJob {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_error", length = 250)
    private String lastError;


    public DispatchJob(UUID orderId) {

        this.orderId = Objects.requireNonNull(orderId);

        this.createdAt = Instant.now();

        this.nextAttemptAt = this.createdAt;

        this.attemptCount = 0;
    }


    // Record a Dispatch Attempt

    public void recordAttempt() {

        validatePending();

        this.attemptCount++;
    }


    // Schedule another attempt

    public void scheduleNextAttempt(
            Instant nextAttemptAt,
            String reason
    ) {

        validatePending();

        this.nextAttemptAt =
                Objects.requireNonNull(nextAttemptAt);

        if (reason != null && reason.length() > 250) {

            this.lastError = reason.substring(0, 250);

        } else {

            this.lastError = reason;
        }
    }


    // Mark dispatch successfully completed

    public void complete(Instant now) {

        if (this.completedAt == null) {

            this.completedAt = now;

            this.lastError = null;
        }
    }


    public boolean isCompleted() {

        return completedAt != null;
    }


    public boolean isDue(Instant now) {

        return !isCompleted()

                && !nextAttemptAt.isAfter(now);
    }


    private void validatePending() {

        if (isCompleted()) {

            throw new IllegalStateException(
                    "Dispatch job is already completed"
            );
        }
    }
}