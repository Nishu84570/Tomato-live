package Tomato_live.dispatch;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiderOfferRepository
        extends JpaRepository<RiderOffer, UUID> {

    // Find an order's active pending offer.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o

            FROM RiderOffer o

            WHERE o.orderId = :orderId

            AND o.status = :status
            """)
    Optional<RiderOffer> findActiveOfferForUpdate(

            @Param("orderId")
            UUID orderId,

            @Param("status")
            OfferStatus status
    );


    // Find the order ID without loading the complete offer.
    @Query("""
            SELECT o.orderId

            FROM RiderOffer o

            WHERE o.id = :offerId

            AND o.riderId = :riderId
            """)
    Optional<UUID> findOrderIdByOfferAndRider(

            @Param("offerId")
            UUID offerId,

            @Param("riderId")
            UUID riderId
    );


    // Lock the offer during accept/reject operations.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o

            FROM RiderOffer o

            WHERE o.id = :offerId
            """)
    Optional<RiderOffer> findByIdForUpdate(

            @Param("offerId")
            UUID offerId
    );


    // Retrieve rider's active, unexpired offers.
    List<RiderOffer>
    findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(

            UUID riderId,

            OfferStatus status,

            Instant now
    );


    // Complete offer attempt history.
    List<RiderOffer> findByOrderIdOrderByCreatedAtDesc(
            UUID orderId
    );


    // Admin monitoring.
    long countByStatus(OfferStatus status);
}