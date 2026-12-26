package Tomato_live.order;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity(name = "FoodOrder")
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "restaurant_id", nullable = false)
    private UUID restaurantId;

    @Column(name = "rider_id")
    private UUID riderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PLACED;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "payment_status",
            nullable = false,
            length = 20
    )
    private PaymentStatus paymentStatus =
            PaymentStatus.PENDING;

    @Column(
            nullable = false,
            precision = 12,
            scale = 2
    )
    private BigDecimal total;

    @Column(nullable = false, length = 800)
    private String description;

    @Column(
            name = "idempotency_key",
            nullable = false,
            length = 180
    )
    private String idempotencyKey;

    @Column(
            name = "request_hash",
            nullable = false,
            length = 64
    )
    private String requestHash;

    @Column(name = "pickup_lat", nullable = false)
    private double pickupLat;

    @Column(name = "pickup_lng", nullable = false)
    private double pickupLng;

    @Column(name = "delivery_lat", nullable = false)
    private double deliveryLat;

    @Column(name = "delivery_lng", nullable = false)
    private double deliveryLng;

    @Column(name = "auto_managed", nullable = false)
    private boolean autoManaged;

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "preparation_due_at")
    private Instant preparationDueAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "picked_up_at")
    private Instant pickedUpAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason", length = 50)
    private String cancellationReason;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    @Version
    private long version;


    // Create a new order
    public Order(

            UUID customerId,
            UUID restaurantId,
            BigDecimal total,
            String description,
            String idempotencyKey,
            String requestHash,
            double pickupLat,
            double pickupLng,
            double deliveryLat,
            double deliveryLng,
            boolean autoManaged

    ) {

        if (total == null || total.signum() <= 0) {

            throw new IllegalArgumentException(
                    "Order total must be positive"
            );
        }

        this.customerId = Objects.requireNonNull(customerId);
        this.restaurantId = Objects.requireNonNull(restaurantId);
        this.total = total;
        this.description = Objects.requireNonNull(description);
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
        this.requestHash = Objects.requireNonNull(requestHash);

        this.pickupLat = pickupLat;
        this.pickupLng = pickupLng;

        this.deliveryLat = deliveryLat;
        this.deliveryLng = deliveryLng;

        this.autoManaged = autoManaged;

        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }


    // Order State Machine
    public void transitionTo(OrderStatus nextStatus) {

        if (!status.canTransitionTo(nextStatus)) {

            throw new IllegalStateException(

                    "Invalid order transition: "
                            + status
                            + " -> "
                            + nextStatus
            );
        }

        if (nextStatus == OrderStatus.ACCEPTED
                && paymentStatus != PaymentStatus.SUCCEEDED) {

            throw new IllegalStateException(
                    "Payment must succeed before acceptance"
            );
        }

        if (nextStatus == OrderStatus.PICKED_UP
                && riderId == null) {

            throw new IllegalStateException(
                    "Rider must be assigned before pickup"
            );
        }

        Instant now = Instant.now();

        switch (nextStatus) {

            case ACCEPTED -> acceptedAt = now;

            case READY -> readyAt = now;

            case PICKED_UP -> pickedUpAt = now;

            case DELIVERED -> deliveredAt = now;

            case CANCELLED -> cancelledAt = now;

            case PLACED ->
                    throw new IllegalStateException(
                            "Cannot return to PLACED"
                    );
        }

        this.status = nextStatus;
        this.updatedAt = now;
    }


    // Internal timeout transition.
    // Ordinary API state transitions remain unchanged.
    void cancelUnconfirmedDemoDelivery() {

        if (!autoManaged
                || status != OrderStatus.PICKED_UP
                || paymentStatus != PaymentStatus.SUCCEEDED
                || riderId == null) {

            throw new IllegalStateException(
                    "Order is not eligible for delivery timeout cancellation"
            );
        }

        Instant now = Instant.now();

        this.status = OrderStatus.CANCELLED;
        this.cancellationReason = "CUSTOMER_UNAVAILABLE";
        this.cancelledAt = now;
        this.updatedAt = now;

        // Payment remains SUCCEEDED.
        // No simulated payment refund is issued.
    }


    // Expected kitchen preparation deadline
    public void schedulePreparation(Instant dueAt) {

        if (status != OrderStatus.ACCEPTED) {

            throw new IllegalStateException(
                    "Order must be accepted first"
            );
        }

        if (dueAt == null || dueAt.isBefore(acceptedAt)) {

            throw new IllegalArgumentException(
                    "Invalid preparation deadline"
            );
        }

        this.preparationDueAt = dueAt;
        this.updatedAt = Instant.now();
    }


    // Successful payment
    public void markPaid() {

        if (paymentStatus == PaymentStatus.SUCCEEDED) {
            return;
        }

        if (status != OrderStatus.PLACED
                || paymentStatus != PaymentStatus.PENDING) {

            throw new IllegalStateException(
                    "Order cannot receive payment"
            );
        }

        this.paymentStatus = PaymentStatus.SUCCEEDED;

        this.paidAt = Instant.now();
        this.updatedAt = this.paidAt;
    }


    // Refund completed
    public void markRefunded() {

        if (paymentStatus == PaymentStatus.REFUNDED) {
            return;
        }

        if (status != OrderStatus.CANCELLED
                || paymentStatus != PaymentStatus.SUCCEEDED) {

            throw new IllegalStateException(
                    "Order is not eligible for refund"
            );
        }

        this.paymentStatus = PaymentStatus.REFUNDED;
        this.updatedAt = Instant.now();
    }


    // Assign Rider
    public void assignRider(UUID riderId) {

        if (status != OrderStatus.READY) {

            throw new IllegalStateException(
                    "Order is not ready for rider assignment"
            );
        }

        if (this.riderId != null) {

            throw new IllegalStateException(
                    "Order already has an assigned rider"
            );
        }

        this.riderId = Objects.requireNonNull(riderId);

        this.assignedAt = Instant.now();
        this.updatedAt = this.assignedAt;
    }


    // Hide from Customer Order History
    public void hideFromHistory() {

        if (!status.isTerminal()) {

            throw new IllegalStateException(
                    "Only completed or cancelled orders can be hidden"
            );
        }

        if (this.hiddenAt == null) {

            this.hiddenAt = Instant.now();
            this.updatedAt = this.hiddenAt;
        }
    }
}