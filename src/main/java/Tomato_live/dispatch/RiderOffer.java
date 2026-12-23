package Tomato_live.dispatch;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "rider_offers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RiderOffer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "rider_id", nullable = false)
    private UUID riderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OfferStatus status = OfferStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;


    public RiderOffer(

            UUID orderId,

            UUID riderId,

            Instant createdAt,

            long timeoutSeconds

    ) {

        if (timeoutSeconds <= 0) {

            throw new IllegalArgumentException(
                    "Offer timeout must be positive"
            );
        }

        this.orderId = Objects.requireNonNull(orderId);

        this.riderId = Objects.requireNonNull(riderId);

        this.createdAt = Objects.requireNonNull(createdAt);

        this.expiresAt = createdAt.plusSeconds(
                timeoutSeconds
        );
    }


    // Accept Offer

    public void accept(Instant now) {

        validatePending();

        if (isExpired(now)) {

            throw new IllegalStateException(
                    "Rider offer has expired"
            );
        }

        this.status = OfferStatus.ACCEPTED;

        this.respondedAt = now;
    }


    // Reject Offer

    public void reject(Instant now) {

        validatePending();

        if (isExpired(now)) {

            throw new IllegalStateException(
                    "Rider offer has expired"
            );
        }

        this.status = OfferStatus.REJECTED;

        this.respondedAt = now;
    }


    // Expire Offer

    public void expire(Instant now) {

        validatePending();

        if (!isExpired(now)) {

            throw new IllegalStateException(
                    "Offer deadline has not passed"
            );
        }

        this.status = OfferStatus.EXPIRED;

        this.respondedAt = now;
    }


    public boolean isExpired(Instant now) {

        return !now.isBefore(expiresAt);
    }


    private void validatePending() {

        if (status != OfferStatus.PENDING) {

            throw new IllegalStateException(
                    "Offer has already been processed"
            );
        }
    }
}