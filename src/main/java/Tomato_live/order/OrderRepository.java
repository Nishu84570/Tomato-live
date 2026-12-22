package Tomato_live.order;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository
        extends JpaRepository<Order, UUID> {

    // Lock order during critical state changes
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o
            FROM FoodOrder o
            WHERE o.id = :orderId
            """)
    Optional<Order> findByIdForUpdate(
            @Param("orderId") UUID orderId
    );

    // Idempotent order creation
    Optional<Order> findByCustomerIdAndIdempotencyKey(
            UUID customerId,
            String idempotencyKey
    );

    // Visible customer order history
    Page<Order>
    findByCustomerIdAndHiddenAtIsNullOrderByCreatedAtDesc(
            UUID customerId,
            Pageable pageable
    );

    // Restaurant orders
    List<Order> findByRestaurantIdAndStatusIn(
            UUID restaurantId,
            Collection<OrderStatus> statuses
    );

    // Rider active orders
    List<Order> findByRiderIdAndStatusIn(
            UUID riderId,
            Collection<OrderStatus> statuses
    );

    // Automatically accept paid demo orders
    List<Order>
    findByAutoManagedTrueAndStatusAndPaymentStatus(
            OrderStatus status,
            PaymentStatus paymentStatus
    );

    // Find automated kitchen orders ready for completion
    List<Order>
    findByAutoManagedTrueAndStatusAndPreparationDueAtLessThanEqual(
            OrderStatus status,
            Instant deadline
    );

    // Count pending kitchen orders
    long countByRestaurantIdAndStatusIn(
            UUID restaurantId,
            Collection<OrderStatus> statuses
    );

    // Operations dashboard
    long countByStatus(OrderStatus status);
}