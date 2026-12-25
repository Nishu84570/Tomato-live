package Tomato_live.wallet;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.sql.ResultSet;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WalletPaymentServiceCoverageTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private WalletService walletService;

    @Mock
    private OrderAuthorizationService authorizationService;

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private NotificationService notificationService;

    @Mock
    private Jwt jwt;

    private WalletPaymentService service;

    private UUID orderId;

    private UUID customerId;

    private UUID transactionId;

    private Order order;

    private final BigDecimal total =
            new BigDecimal("250.00");

    @BeforeEach
    void setUp() {

        orderId = UUID.randomUUID();

        customerId = UUID.randomUUID();

        transactionId = UUID.randomUUID();

        service = new WalletPaymentService(
                orderRepository,
                walletService,
                authorizationService,
                jdbc,
                notificationService
        );

        order = new Order(
                customerId,
                UUID.randomUUID(),
                total,
                "Wallet payment test",
                UUID.randomUUID().toString(),
                "wallet-payment-test-hash",
                28.9845,
                77.7064,
                28.9900,
                77.7100,
                false
        );

        ReflectionTestUtils.setField(
                order,
                "id",
                orderId
        );
    }

    @Test
    void shouldCompleteSuccessfulWalletPayment()
            throws Exception {

        preparePayment();

        ResultSet receipt = receiptRow();

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(orderId)
        )).thenReturn(List.of())

                .thenAnswer(invocation -> {

                    RowMapper<?> mapper =
                            invocation.getArgument(1);

                    return List.of(
                            mapper.mapRow(receipt, 0)
                    );
                });

        when(jdbc.queryForObject(
                anyString(),
                eq(Boolean.class),
                eq(orderId)
        )).thenReturn(true);

        when(walletService.debit(
                customerId,
                total,
                WalletTransactionReason.ORDER_PAYMENT,
                orderId.toString()
        )).thenReturn(walletTransaction(
                transactionId,
                WalletTransactionReason.ORDER_PAYMENT
        ));

        var result = service.pay(orderId, jwt);

        assertEquals(
                PaymentStatus.SUCCEEDED,
                order.getPaymentStatus()
        );

        assertEquals(
                PaymentStatus.SUCCEEDED,
                result.paymentStatus()
        );

        assertEquals(total, result.amount());

        assertEquals(
                transactionId,
                result.transactionId()
        );

        assertFalse(result.replayed());

        verify(orderRepository)
                .saveAndFlush(order);

        verify(notificationService)
                .createNotification(
                        eq(customerId),
                        eq(NotificationType.PAYMENT_SUCCEEDED),
                        anyString(),
                        anyString(),
                        eq(orderId),
                        eq("PAYMENT_SUCCEEDED:" + orderId)
                );
    }

    @Test
    void shouldReplayExistingPaymentWithoutSecondDebit()
            throws Exception {

        preparePayment();

        order.markPaid();

        prepareReceipt();

        var result = service.pay(orderId, jwt);

        assertTrue(result.replayed());

        assertEquals(total, result.amount());

        verifyNoInteractions(walletService);

        verifyNoInteractions(notificationService);
    }

    @Test
    void shouldRejectInconsistentPaymentReceipt()
            throws Exception {

        preparePayment();

        prepareReceipt();

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.pay(orderId, jwt)
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectNonCatalogueOrder() {

        preparePayment();

        when(jdbc.queryForObject(
                anyString(),
                eq(Boolean.class),
                eq(orderId)
        )).thenReturn(false);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.pay(orderId, jwt)
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectPaymentForCancelledOrder() {

        preparePayment();

        order.transitionTo(OrderStatus.CANCELLED);

        when(jdbc.queryForObject(
                anyString(),
                eq(Boolean.class),
                eq(orderId)
        )).thenReturn(true);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.pay(orderId, jwt)
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectInsufficientWalletBalance() {

        preparePayment();

        when(jdbc.queryForObject(
                anyString(),
                eq(Boolean.class),
                eq(orderId)
        )).thenReturn(true);

        when(walletService.debit(
                customerId,
                total,
                WalletTransactionReason.ORDER_PAYMENT,
                orderId.toString()
        )).thenThrow(
                new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient wallet balance"
                )
        );

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.pay(orderId, jwt)
        );

        assertEquals(
                PaymentStatus.PENDING,
                order.getPaymentStatus()
        );

        verify(orderRepository, never())
                .saveAndFlush(any());

        verifyNoInteractions(notificationService);
    }

    @Test
    void shouldReturnStoredPaymentReceipt()
            throws Exception {

        order.markPaid();

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.of(order));

        prepareReceipt();

        var result =
                service.getPayment(orderId, jwt);

        assertEquals(
                transactionId,
                result.transactionId()
        );

        assertEquals(total, result.amount());

        assertEquals(
                new BigDecimal("250.00"),
                result.balanceAfterPayment()
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectMissingReceipt() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findById(orderId))
                .thenReturn(Optional.of(order));

        assertStatus(
                HttpStatus.NOT_FOUND,
                () -> service.getPayment(orderId, jwt)
        );
    }

    @Test
    void shouldRefundCancelledWalletPayment()
            throws Exception {

        order.markPaid();

        order.transitionTo(OrderStatus.CANCELLED);

        prepareReceipt();

        UUID refundId = UUID.randomUUID();

        when(walletService.credit(
                customerId,
                total,
                WalletTransactionReason.ORDER_REFUND,
                orderId.toString()
        )).thenReturn(walletTransaction(
                refundId,
                WalletTransactionReason.ORDER_REFUND
        ));

        when(jdbc.update(
                anyString(),
                eq(refundId),
                eq(orderId)
        )).thenReturn(1);

        service.refundCancelledOrder(order);

        assertEquals(
                PaymentStatus.REFUNDED,
                order.getPaymentStatus()
        );

        verify(notificationService)
                .createNotification(
                        eq(customerId),
                        eq(NotificationType.REFUND_COMPLETED),
                        anyString(),
                        anyString(),
                        eq(orderId),
                        eq("REFUND_COMPLETED:" + orderId)
                );
    }

    @Test
    void shouldRefundVerifiedMockProviderPayment() {

        order.markPaid();

        order.transitionTo(OrderStatus.CANCELLED);

        when(jdbc.update(
                anyString(),
                eq(orderId),
                eq(total)
        )).thenReturn(1);

        service.refundCancelledOrder(order);

        assertEquals(
                PaymentStatus.REFUNDED,
                order.getPaymentStatus()
        );

        verifyNoInteractions(walletService);
    }

    @Test
    void shouldRejectUnverifiedMockProviderRefund() {

        order.markPaid();

        order.transitionTo(OrderStatus.CANCELLED);

        when(jdbc.queryForObject(
                anyString(),
                eq(Boolean.class),
                eq(orderId),
                eq(total)
        )).thenReturn(false);

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.refundCancelledOrder(order)
        );

        assertEquals(
                PaymentStatus.SUCCEEDED,
                order.getPaymentStatus()
        );

        verifyNoInteractions(notificationService);
    }

    private void preparePayment() {

        when(authorizationService.requireCustomer(jwt))
                .thenReturn(customerId);

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));
    }

    private void prepareReceipt() throws Exception {

        ResultSet receipt = receiptRow();

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(orderId)
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return List.of(
                    mapper.mapRow(receipt, 0)
            );
        });
    }

    private ResultSet receiptRow() throws Exception {

    ResultSet rs = mock(ResultSet.class);

    when(rs.getObject(
            "order_id",
            UUID.class
    )).thenReturn(orderId);

    when(rs.getObject(
            "customer_id",
            UUID.class
    )).thenReturn(customerId);

    when(rs.getObject(
            "payment_transaction_id",
            UUID.class
    )).thenReturn(transactionId);

    when(rs.getObject(
            "refund_transaction_id",
            UUID.class
    )).thenReturn(null);

    when(rs.getObject(
            "refunded_at",
            OffsetDateTime.class
    )).thenReturn(null);

    when(rs.getBigDecimal("amount"))
            .thenReturn(total);

    when(rs.getBigDecimal("balance_after"))
            .thenReturn(new BigDecimal("250.00"));

    when(rs.getObject(
            "paid_at",
            OffsetDateTime.class
    )).thenReturn(OffsetDateTime.now());

    return rs;
}
    private WalletRepository.WalletTransaction walletTransaction(
            UUID id,
            WalletTransactionReason reason
    ) {

        return new WalletRepository.WalletTransaction(
                id,
                customerId,
                reason.getTransactionType(),
                reason,
                total,
                reason == WalletTransactionReason.ORDER_REFUND
                        ? new BigDecimal("500.00")
                        : new BigDecimal("250.00"),
                orderId.toString(),
                Instant.now()
        );
    }

    private void assertStatus(
            HttpStatus status,
            org.junit.jupiter.api.function.Executable action
    ) {

        var exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(status, exception.getStatusCode());
    }
}