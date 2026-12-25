package Tomato_live.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OrderStateMachineTest {

    private Order order;

    @BeforeEach
    void setUp() {

        order = new Order(
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("250.00"),
                "Pizza and Burger",
                "test-idempotency-key",
                "test-request-hash",
                28.9845,
                77.7064,
                28.9900,
                77.7100,
                true
        );
    }

    @Test
    void shouldCreateOrderWithPlacedStatus() {

        assertEquals(
                OrderStatus.PLACED,
                order.getStatus()
        );

        assertEquals(
                PaymentStatus.PENDING,
                order.getPaymentStatus()
        );

        assertNull(order.getRiderId());
        assertNotNull(order.getCreatedAt());
    }

    @Test
    void shouldMarkPaymentSuccessful() {

        order.markPaid();

        assertEquals(
                PaymentStatus.SUCCEEDED,
                order.getPaymentStatus()
        );

        assertNotNull(order.getPaidAt());
    }

    @Test
    void shouldNotAcceptUnpaidOrder() {

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.ACCEPTED)
        );

        assertEquals(
                OrderStatus.PLACED,
                order.getStatus()
        );
    }

    @Test
    void shouldAcceptPaidOrder() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        assertEquals(
                OrderStatus.ACCEPTED,
                order.getStatus()
        );

        assertNotNull(order.getAcceptedAt());
    }

    @Test
    void shouldNotSkipOrderStates() {

        order.markPaid();

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.READY)
        );

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.DELIVERED)
        );
    }

    @Test
    void shouldSchedulePreparationAfterAcceptance() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        Instant deadline =
                Instant.now().plusSeconds(120);

        order.schedulePreparation(deadline);

        assertEquals(
                deadline,
                order.getPreparationDueAt()
        );
    }

    @Test
    void shouldNotSchedulePreparationBeforeAcceptance() {

        assertThrows(
                IllegalStateException.class,
                () -> order.schedulePreparation(
                        Instant.now().plusSeconds(120)
                )
        );
    }

    @Test
    void shouldRejectInvalidPreparationDeadline() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        assertThrows(
                IllegalArgumentException.class,
                () -> order.schedulePreparation(
                        order.getAcceptedAt().minusSeconds(1)
                )
        );
    }

    @Test
    void shouldNotAssignRiderBeforeOrderIsReady() {

        assertThrows(
                IllegalStateException.class,
                () -> order.assignRider(UUID.randomUUID())
        );
    }

    @Test
    void shouldAssignRiderToReadyOrder() {

        makeOrderReady();

        UUID riderId = UUID.randomUUID();

        order.assignRider(riderId);

        assertEquals(
                riderId,
                order.getRiderId()
        );

        assertNotNull(order.getAssignedAt());
    }

    @Test
    void shouldPreventDoubleRiderAssignment() {

        makeOrderReady();

        UUID firstRider = UUID.randomUUID();

        order.assignRider(firstRider);

        assertThrows(
                IllegalStateException.class,
                () -> order.assignRider(UUID.randomUUID())
        );

        assertEquals(
                firstRider,
                order.getRiderId()
        );
    }

    @Test
    void shouldNotAllowPickupWithoutRider() {

        makeOrderReady();

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.PICKED_UP)
        );
    }

    @Test
    void shouldCompleteEntireDeliveryLifecycle() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        order.transitionTo(OrderStatus.READY);

        order.assignRider(UUID.randomUUID());

        order.transitionTo(OrderStatus.PICKED_UP);

        order.transitionTo(OrderStatus.DELIVERED);

        assertEquals(
                OrderStatus.DELIVERED,
                order.getStatus()
        );

        assertNotNull(order.getAcceptedAt());
        assertNotNull(order.getReadyAt());
        assertNotNull(order.getPickedUpAt());
        assertNotNull(order.getDeliveredAt());
    }

    @Test
    void shouldCancelPlacedOrder() {

        order.transitionTo(OrderStatus.CANCELLED);

        assertEquals(
                OrderStatus.CANCELLED,
                order.getStatus()
        );

        assertNotNull(order.getCancelledAt());
    }

    @Test
    void shouldCancelAcceptedOrder() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        order.transitionTo(OrderStatus.CANCELLED);

        assertEquals(
                OrderStatus.CANCELLED,
                order.getStatus()
        );
    }

    @Test
    void shouldNotCancelReadyOrder() {

        makeOrderReady();

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.CANCELLED)
        );
    }

    @Test
    void shouldNotModifyCancelledOrder() {

        order.transitionTo(OrderStatus.CANCELLED);

        assertThrows(
                IllegalStateException.class,
                () -> order.transitionTo(OrderStatus.ACCEPTED)
        );
    }

    @Test
    void shouldRefundPaidCancelledOrder() {

        order.markPaid();

        order.transitionTo(OrderStatus.CANCELLED);

        order.markRefunded();

        assertEquals(
                PaymentStatus.REFUNDED,
                order.getPaymentStatus()
        );
    }

    @Test
    void shouldNotRefundActiveOrder() {

        order.markPaid();

        assertThrows(
                IllegalStateException.class,
                order::markRefunded
        );
    }

    @Test
    void shouldNotRefundUnpaidOrder() {

        order.transitionTo(OrderStatus.CANCELLED);

        assertThrows(
                IllegalStateException.class,
                order::markRefunded
        );
    }

    @Test
    void shouldNotChangePaymentTimestampOnRepeatedPayment() {

        order.markPaid();

        Instant originalPaidAt = order.getPaidAt();

        order.markPaid();

        assertEquals(
                originalPaidAt,
                order.getPaidAt()
        );
    }

    @Test
    void shouldNotHideActiveOrder() {

        assertThrows(
                IllegalStateException.class,
                order::hideFromHistory
        );
    }

    @Test
    void shouldHideCancelledOrderFromHistory() {

        order.transitionTo(OrderStatus.CANCELLED);

        order.hideFromHistory();

        assertNotNull(order.getHiddenAt());

        assertEquals(
                OrderStatus.CANCELLED,
                order.getStatus()
        );
    }

    @Test
    void shouldNotChangeHiddenTimestampOnRepeatedDeletion() {

        order.transitionTo(OrderStatus.CANCELLED);

        order.hideFromHistory();

        Instant originalHiddenAt = order.getHiddenAt();

        order.hideFromHistory();

        assertEquals(
                originalHiddenAt,
                order.getHiddenAt()
        );
    }

    private void makeOrderReady() {

        order.markPaid();

        order.transitionTo(OrderStatus.ACCEPTED);

        order.transitionTo(OrderStatus.READY);
    }
}