package Tomato_live.rewards;

import Tomato_live.wallet.WalletRepository;
import Tomato_live.wallet.WalletService;
import Tomato_live.wallet.WalletTransactionReason;
import Tomato_live.wallet.WalletTransactionType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import java.sql.ResultSet;

import java.time.Instant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CashbackServiceCoverageTest {

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private WalletService walletService;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private CashbackService service;

    private UUID customerId;

    private UUID orderId;

    @BeforeEach
    void setUp() {

        customerId = UUID.randomUUID();

        orderId = UUID.randomUUID();

        service = new CashbackService(
                jdbc,
                walletService,
                walletRepository,
                transactionManager
        );
    }

    @Test
    void shouldReportPendingCashbackForDeliveredOrder()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                "250.00",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals("PENDING", result.status());

        assertEquals(
                new BigDecimal("5.00"),
                result.amount()
        );
    }

    @Test
    void shouldWaitUntilOrderIsDelivered()
            throws Exception {

        prepareOrder(
                "PICKED_UP",
                "SUCCEEDED",
                "500.00",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                "AWAITING_DELIVERY",
                result.status()
        );

        assertEquals(
                new BigDecimal("10.00"),
                result.amount()
        );
    }

    @Test
    void shouldApplyMaximumCashbackLimit()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                "10000.00",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                new BigDecimal("50.00"),
                result.amount()
        );
    }

    @Test
    void shouldRoundCashbackDownToTwoDecimalPlaces()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                "123.99",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                new BigDecimal("2.47"),
                result.amount()
        );
    }

    @Test
    void shouldRejectCashbackWithoutWalletPayment()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                null,
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                "NOT_ELIGIBLE",
                result.status()
        );
    }

    @Test
    void shouldRejectCashbackForRefundedOrder()
            throws Exception {

        prepareOrder(
                "CANCELLED",
                "REFUNDED",
                "250.00",
                true
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                "NOT_ELIGIBLE",
                result.status()
        );
    }

    @Test
    void shouldRejectCashbackForUnpaidOrder()
            throws Exception {

        prepareOrder(
                "PLACED",
                "PENDING",
                "250.00",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                "NOT_ELIGIBLE",
                result.status()
        );
    }

    @Test
    void shouldRejectCashbackBelowMinimumValue()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                "0.10",
                false
        );

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals(
                "NOT_ELIGIBLE",
                result.status()
        );

        assertEquals(
                new BigDecimal("0.00"),
                result.amount()
        );
    }

    @Test
    void shouldReturnAlreadyCreditedCashback()
            throws Exception {

        prepareOrder(
                "DELIVERED",
                "SUCCEEDED",
                "250.00",
                false
        );

        UUID transactionId = UUID.randomUUID();

        var transaction =
                new WalletRepository.WalletTransaction(
                        transactionId,
                        customerId,
                        WalletTransactionType.CREDIT,
                        WalletTransactionReason.DELIVERY_CASHBACK,
                        new BigDecimal("5.00"),
                        new BigDecimal("505.00"),
                        orderId.toString(),
                        Instant.now()
                );

        when(walletRepository.findTransaction(
                customerId,
                WalletTransactionReason.DELIVERY_CASHBACK,
                orderId.toString()
        )).thenReturn(Optional.of(transaction));

        var result = service.getCashbackStatus(
                customerId,
                orderId
        );

        assertEquals("CREDITED", result.status());

        assertEquals(
                transactionId,
                result.transactionId()
        );
    }

    @Test
    void shouldRejectMissingOrForeignOrder() {

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getCashbackStatus(
                        customerId,
                        orderId
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(walletRepository);
    }

    @Test
    void shouldProcessCashbackWorker()
            throws Exception {

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<UUID>>any(),
                eq(20)
        )).thenReturn(List.of(orderId));

        TransactionStatus status =
                mock(TransactionStatus.class);

        when(transactionManager.getTransaction(
                any(TransactionDefinition.class)
        )).thenReturn(status);

        ResultSet rs = mock(ResultSet.class);

        when(rs.getObject("id", UUID.class))
                .thenReturn(orderId);

        when(rs.getObject("customer_id", UUID.class))
                .thenReturn(customerId);

        when(rs.getBigDecimal("amount"))
                .thenReturn(new BigDecimal("250.00"));

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(orderId)
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return List.of(
                    mapper.mapRow(rs, 0)
            );
        });

        service.processPendingCashbacks();

        verify(walletService).credit(
                customerId,
                new BigDecimal("5.00"),
                WalletTransactionReason.DELIVERY_CASHBACK,
                orderId.toString()
        );

        verify(transactionManager).commit(status);
    }

    @Test
    void shouldHandleCashbackWorkerDatabaseFailure() {

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<UUID>>any(),
                eq(20)
        )).thenThrow(
                new IllegalStateException(
                        "Database unavailable"
                )
        );

        assertDoesNotThrow(
                () -> service.processPendingCashbacks()
        );

        verifyNoInteractions(walletService);
    }

    private void prepareOrder(
            String status,
            String paymentStatus,
            String amount,
            boolean refunded
    ) throws Exception {

        ResultSet rs = mock(ResultSet.class);

        when(rs.getString("status"))
                .thenReturn(status);

        when(rs.getString("payment_status"))
                .thenReturn(paymentStatus);

        when(rs.getBigDecimal("amount"))
                .thenReturn(
                        amount == null
                                ? null
                                : new BigDecimal(amount)
                );

        when(rs.getBoolean("refunded"))
                .thenReturn(refunded);

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(orderId),
                eq(customerId)
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return List.of(
                    mapper.mapRow(rs, 0)
            );
        });
    }
}