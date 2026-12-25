package Tomato_live.wallet;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;
import Tomato_live.order.OrderAuthorizationService;

import Tomato_live.wallet.dto.WalletPaymentResponse;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.Optional;
import java.util.UUID;

@Service
public class WalletPaymentService {

    private final OrderRepository orderRepository;

    private final WalletService walletService;

    private final OrderAuthorizationService authorizationService;

    private final JdbcTemplate jdbc;

    private final NotificationService notificationService;

    public WalletPaymentService(
            OrderRepository orderRepository,
            WalletService walletService,
            OrderAuthorizationService authorizationService,
            JdbcTemplate jdbc,
            NotificationService notificationService
    ) {
        this.orderRepository = orderRepository;
        this.walletService = walletService;
        this.authorizationService = authorizationService;
        this.jdbc = jdbc;
        this.notificationService = notificationService;
    }

    // Process virtual wallet payment.

    @Transactional
    public WalletPaymentResponse pay(
            UUID orderId,
            Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        // Lock order before modifying wallet and payment records.

        Order order =
                orderRepository.findByIdForUpdate(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        if (!customerId.equals(order.getCustomerId())) {

            throw forbidden(
                    "You cannot pay for another customer's order"
            );
        }

        // Return existing receipt for repeated payment requests.

        Optional<PaymentReceipt> existingPayment =
                findPaymentReceipt(orderId);

        if (existingPayment.isPresent()) {

            if (order.getPaymentStatus()
                    == PaymentStatus.PENDING) {

                throw conflict(
                        "Payment records are inconsistent"
                );
            }

            return buildResponse(

                    order,

                    existingPayment.get(),

                    true
            );
        }

        // Only catalogue orders support virtual wallet payment.

        Boolean catalogueOrder = jdbc.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1

                    FROM order_items

                    WHERE order_id = ?
                )
                """,

                Boolean.class,

                orderId
        );

        if (!Boolean.TRUE.equals(catalogueOrder)) {

            throw conflict(
                    "This order requires the mock payment provider"
            );
        }

        if (order.getStatus() != OrderStatus.PLACED) {

            throw conflict(
                    "Only placed orders can be paid"
            );
        }

        if (order.getPaymentStatus()
                != PaymentStatus.PENDING) {

            throw conflict(
                    "Order payment has already been processed"
            );
        }

        // Never trust an amount supplied by the frontend.

        BigDecimal amount = order.getTotal();

        // Atomically debit customer wallet.

        WalletRepository.WalletTransaction transaction =
                walletService.debit(

                        customerId,

                        amount,

                        WalletTransactionReason.ORDER_PAYMENT,

                        orderId.toString()
                );

        // Store successful payment receipt.

        jdbc.update(
                """
                INSERT INTO wallet_order_payments (

                    order_id,

                    customer_id,

                    payment_transaction_id,

                    amount
                )

                VALUES (?, ?, ?, ?)
                """,

                orderId,

                customerId,

                transaction.id(),

                amount
        );

        try {

            order.markPaid();

        } catch (IllegalStateException exception) {

            throw conflict(exception.getMessage());
        }

        orderRepository.saveAndFlush(order);

        // Notify customer of successful virtual payment.

        notificationService.createNotification(

                customerId,

                NotificationType.PAYMENT_SUCCEEDED,

                "Wallet payment successful",

                "Your food order payment has been completed.",

                orderId,

                "PAYMENT_SUCCEEDED:" + orderId
        );

        PaymentReceipt receipt =
                findPaymentReceipt(orderId)
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Payment receipt was not created"
                                )
                        );

        return buildResponse(

                order,

                receipt,

                false
        );
    }

    // Get wallet payment receipt.

    @Transactional(readOnly = true)
    public WalletPaymentResponse getPayment(
            UUID orderId,
            Jwt jwt
    ) {

        UUID customerId =
                authorizationService.requireCustomer(jwt);

        Order order =
                orderRepository.findById(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        if (!customerId.equals(order.getCustomerId())) {

            throw forbidden(
                    "You cannot access this payment"
            );
        }

        PaymentReceipt receipt =
                findPaymentReceipt(orderId)
                        .orElseThrow(() ->
                                notFound("Wallet payment not found")
                        );

        return buildResponse(

                order,

                receipt,

                false
        );
    }

    // Automatically refund eligible cancelled orders.
    // Must execute inside the caller's order transaction.

    @Transactional(propagation = Propagation.MANDATORY)
    public void refundCancelledOrder(Order order) {

        if (order.getStatus() != OrderStatus.CANCELLED) {

            throw conflict(
                    "Only cancelled orders can be refunded"
            );
        }

        // Prevent duplicate refunds.

        if (order.getPaymentStatus()
                == PaymentStatus.REFUNDED) {

            return;
        }

        // No payment was collected.

        if (order.getPaymentStatus()
                != PaymentStatus.SUCCEEDED) {

            return;
        }

        Optional<PaymentReceipt> existingPayment =
                findPaymentReceipt(order.getId());

        boolean walletRefund =
                existingPayment.isPresent();

        if (walletRefund) {

            refundWalletPayment(
                    order,
                    existingPayment.get()
            );

        } else {

            refundMockProviderPayment(order);
        }

        try {

            order.markRefunded();

        } catch (IllegalStateException exception) {

            throw conflict(exception.getMessage());
        }

        notificationService.createNotification(

                order.getCustomerId(),

                NotificationType.REFUND_COMPLETED,

                "Order refund completed",

                walletRefund

                        ? "Your order amount has been returned to your virtual wallet."

                        : "Your mock-provider payment refund has been recorded.",

                order.getId(),

                "REFUND_COMPLETED:" + order.getId()
        );
    }

    // Refund virtual wallet payment.

    private void refundWalletPayment(
            Order order,
            PaymentReceipt receipt
    ) {

        if (!order.getCustomerId().equals(
                receipt.customerId()
        )

                || order.getTotal().compareTo(
                        receipt.amount()
                ) != 0) {

            throw conflict(
                    "Payment receipt does not match the order"
            );
        }

        if (receipt.refundedAt() != null) {

            throw conflict(
                    "Payment refund records are inconsistent"
            );
        }

        WalletRepository.WalletTransaction refundTransaction =
                walletService.credit(

                        order.getCustomerId(),

                        receipt.amount(),

                        WalletTransactionReason.ORDER_REFUND,

                        order.getId().toString()
                );

        int updated = jdbc.update(
                """
                UPDATE wallet_order_payments

                SET refund_transaction_id = ?,

                    refunded_at = clock_timestamp()

                WHERE order_id = ?

                  AND refund_transaction_id IS NULL
                """,

                refundTransaction.id(),

                order.getId()
        );

        if (updated != 1) {

            throw conflict(
                    "Payment refund could not be completed"
            );
        }
    }

    // Record refunded evaluation mock-provider payment.

    private void refundMockProviderPayment(Order order) {

        int inserted = jdbc.update(
                """
                INSERT INTO mock_payment_refunds (

                    order_id,

                    amount
                )

                SELECT

                    order_id,

                    amount

                FROM payment_webhook_events

                WHERE order_id = ?

                  AND amount = ?

                ON CONFLICT (order_id)

                DO NOTHING
                """,

                order.getId(),

                order.getTotal()
        );

        if (inserted != 1) {

            Boolean existingRefund = jdbc.queryForObject(
                    """
                    SELECT EXISTS (
                        SELECT 1

                        FROM mock_payment_refunds

                        WHERE order_id = ?

                          AND amount = ?
                    )
                    """,

                    Boolean.class,

                    order.getId(),

                    order.getTotal()
            );

            if (!Boolean.TRUE.equals(existingRefund)) {

                throw conflict(
                        "A verified mock payment was not found"
                );
            }
        }
    }

    // Retrieve stored wallet payment receipt.

    private Optional<PaymentReceipt> findPaymentReceipt(
            UUID orderId
    ) {

        String sql = """
                SELECT

                    p.order_id,

                    p.customer_id,

                    p.payment_transaction_id,

                    p.refund_transaction_id,

                    p.amount,

                    p.paid_at,

                    p.refunded_at,

                    t.balance_after

                FROM wallet_order_payments p

                JOIN wallet_transactions t

                    ON t.id = p.payment_transaction_id

                WHERE p.order_id = ?
                """;

        return jdbc.query(

                sql,

                (rs, rowNum) -> {

                    OffsetDateTime refundedAt =
                            rs.getObject(

                                    "refunded_at",

                                    OffsetDateTime.class
                            );

                    return new PaymentReceipt(

                            rs.getObject(
                                    "order_id",
                                    UUID.class
                            ),

                            rs.getObject(
                                    "customer_id",
                                    UUID.class
                            ),

                            rs.getObject(
                                    "payment_transaction_id",
                                    UUID.class
                            ),

                            rs.getObject(
                                    "refund_transaction_id",
                                    UUID.class
                            ),

                            rs.getBigDecimal("amount"),

                            rs.getBigDecimal("balance_after"),

                            rs.getObject(
                                    "paid_at",
                                    OffsetDateTime.class
                            ).toInstant(),

                            refundedAt == null

                                    ? null

                                    : refundedAt.toInstant()
                    );
                },

                orderId

        ).stream().findFirst();
    }

    // Build wallet payment API response.

    private WalletPaymentResponse buildResponse(
            Order order,
            PaymentReceipt receipt,
            boolean replayed
    ) {

        return new WalletPaymentResponse(

                order.getId(),

                order.getStatus(),

                order.getPaymentStatus(),

                receipt.amount(),

                receipt.paymentTransactionId(),

                receipt.balanceAfterPayment(),

                receipt.paidAt(),

                receipt.refundTransactionId(),

                receipt.refundedAt(),

                replayed
        );
    }

    private ResponseStatusException conflict(String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private ResponseStatusException forbidden(String message) {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                message
        );
    }

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    private record PaymentReceipt(

            UUID orderId,

            UUID customerId,

            UUID paymentTransactionId,

            UUID refundTransactionId,

            BigDecimal amount,

            BigDecimal balanceAfterPayment,

            Instant paidAt,

            Instant refundedAt

    ) {}
}