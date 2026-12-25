package Tomato_live.dispatch;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RiderOfferTest {

    private RiderOffer offer;

    private Instant createdAt;

    private UUID orderId;

    private UUID riderId;

    @BeforeEach
    void setUp() {

        createdAt = Instant.parse(
                "2026-12-22T10:00:00Z"
        );

        orderId = UUID.randomUUID();

        riderId = UUID.randomUUID();

        offer = new RiderOffer(
                orderId,
                riderId,
                createdAt,
                30
        );
    }

    @Test
    void shouldCreatePendingOffer() {

        assertEquals(
                OfferStatus.PENDING,
                offer.getStatus()
        );

        assertEquals(orderId, offer.getOrderId());

        assertEquals(riderId, offer.getRiderId());

        assertEquals(createdAt, offer.getCreatedAt());

        assertEquals(
                createdAt.plusSeconds(30),
                offer.getExpiresAt()
        );

        assertNull(offer.getRespondedAt());
    }

    @Test
    void shouldAcceptOfferBeforeDeadline() {

        Instant acceptedAt =
                createdAt.plusSeconds(10);

        offer.accept(acceptedAt);

        assertEquals(
                OfferStatus.ACCEPTED,
                offer.getStatus()
        );

        assertEquals(
                acceptedAt,
                offer.getRespondedAt()
        );
    }

    @Test
    void shouldAcceptOfferImmediatelyBeforeDeadline() {

        Instant acceptedAt =
                offer.getExpiresAt().minusNanos(1);

        offer.accept(acceptedAt);

        assertEquals(
                OfferStatus.ACCEPTED,
                offer.getStatus()
        );
    }

    @Test
    void shouldRejectAcceptanceAtExactDeadline() {

        assertThrows(
                IllegalStateException.class,
                () -> offer.accept(
                        createdAt.plusSeconds(30)
                )
        );

        assertEquals(
                OfferStatus.PENDING,
                offer.getStatus()
        );
    }

    @Test
    void shouldRejectAcceptanceAfterDeadline() {

        assertThrows(
                IllegalStateException.class,
                () -> offer.accept(
                        createdAt.plusSeconds(31)
                )
        );
    }

    @Test
    void shouldRejectPendingOffer() {

        Instant rejectedAt =
                createdAt.plusSeconds(5);

        offer.reject(rejectedAt);

        assertEquals(
                OfferStatus.REJECTED,
                offer.getStatus()
        );

        assertEquals(
                rejectedAt,
                offer.getRespondedAt()
        );
    }

    @Test
    void shouldNotRejectExpiredOffer() {

        assertThrows(
                IllegalStateException.class,
                () -> offer.reject(
                        createdAt.plusSeconds(31)
                )
        );
    }

    @Test
    void shouldExpireOfferAtExactDeadline() {

        Instant expiredAt =
                createdAt.plusSeconds(30);

        offer.expire(expiredAt);

        assertEquals(
                OfferStatus.EXPIRED,
                offer.getStatus()
        );

        assertEquals(
                expiredAt,
                offer.getRespondedAt()
        );
    }

    @Test
    void shouldNotExpireOfferBeforeDeadline() {

        assertThrows(
                IllegalStateException.class,
                () -> offer.expire(
                        createdAt.plusSeconds(29)
                )
        );

        assertEquals(
                OfferStatus.PENDING,
                offer.getStatus()
        );
    }

    @Test
    void shouldNotAcceptOfferTwice() {

        offer.accept(createdAt.plusSeconds(5));

        assertThrows(
                IllegalStateException.class,
                () -> offer.accept(
                        createdAt.plusSeconds(6)
                )
        );
    }

    @Test
    void shouldNotAcceptRejectedOffer() {

        offer.reject(createdAt.plusSeconds(5));

        assertThrows(
                IllegalStateException.class,
                () -> offer.accept(
                        createdAt.plusSeconds(6)
                )
        );
    }

    @Test
    void shouldNotRejectAcceptedOffer() {

        offer.accept(createdAt.plusSeconds(5));

        assertThrows(
                IllegalStateException.class,
                () -> offer.reject(
                        createdAt.plusSeconds(6)
                )
        );
    }

    @Test
    void shouldNotExpireAcceptedOffer() {

        offer.accept(createdAt.plusSeconds(5));

        assertThrows(
                IllegalStateException.class,
                () -> offer.expire(
                        createdAt.plusSeconds(31)
                )
        );
    }

    @Test
    void shouldDetectExpiryBoundaryCorrectly() {

        assertFalse(
                offer.isExpired(
                        createdAt.plusSeconds(29)
                )
        );

        assertTrue(
                offer.isExpired(
                        createdAt.plusSeconds(30)
                )
        );

        assertTrue(
                offer.isExpired(
                        createdAt.plusSeconds(31)
                )
        );
    }

    @Test
    void shouldRejectInvalidTimeout() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new RiderOffer(
                        orderId,
                        riderId,
                        createdAt,
                        0
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new RiderOffer(
                        orderId,
                        riderId,
                        createdAt,
                        -30
                )
        );
    }
}