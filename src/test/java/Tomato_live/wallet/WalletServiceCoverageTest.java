package Tomato_live.wallet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static Tomato_live.wallet.WalletTransactionReason.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WalletServiceCoverageTest {

    @Mock
    private WalletRepository repository;

    private WalletService service;

    private UUID customerId;

    @BeforeEach
    void setUp() {

        customerId = UUID.randomUUID();

        service = new WalletService(repository);
    }

    @Test
    void shouldCreateWalletWithWelcomeBonus() {

        when(repository.findBalanceForUpdate(customerId))
                .thenReturn(Optional.of(money("0.00")));

        var transaction = transaction(
                WELCOME_BONUS,
                "500.00",
                "500.00",
                "WELCOME_V1"
        );

        when(repository.insertTransaction(
                customerId,
                WELCOME_BONUS,
                money("500.00"),
                money("500.00"),
                "WELCOME_V1"
        )).thenReturn(transaction);

        var response = service.getWallet(customerId);

        assertEquals(customerId, response.customerId());

        assertEquals(
                money("500.00"),
                response.balance()
        );

        assertEquals(
                "TOMATO_COIN",
                response.currency()
        );

        verify(repository)
                .createWalletIfAbsent(customerId);

        verify(repository)
                .updateBalance(customerId, money("500.00"));
    }

    @Test
    void shouldNotDuplicateWelcomeBonus() {

        existingWallet("750.00");

        var response = service.getWallet(customerId);

        assertEquals(
                money("750.00"),
                response.balance()
        );

        verify(repository, never())
                .updateBalance(any(), any());

        verify(repository, never())
                .insertTransaction(
                        any(), any(), any(), any(), any()
                );
    }

    @Test
    void shouldRejectUnavailableWallet() {

        when(repository.findBalanceForUpdate(customerId))
                .thenReturn(Optional.empty());

        assertStatus(
                HttpStatus.FORBIDDEN,
                () -> service.getWallet(customerId)
        );
    }

    @Test
    void shouldCreditDailyCheckInReward() {

        existingWallet("500.00");

        String reference = LocalDate.now(
                ZoneId.of("Asia/Kolkata")
        ).toString();

        var expected = transaction(
                DAILY_CHECK_IN,
                "25.00",
                "525.00",
                reference
        );

        when(repository.insertTransaction(
                customerId,
                DAILY_CHECK_IN,
                money("25.00"),
                money("525.00"),
                reference
        )).thenReturn(expected);

        var result =
                service.claimDailyCheckIn(customerId);

        assertEquals(expected, result);

        verify(repository)
                .updateBalance(customerId, money("525.00"));
    }

    @Test
    void shouldPreventRepeatedDailyReward() {

        existingWallet("525.00");

        String reference = LocalDate.now(
                ZoneId.of("Asia/Kolkata")
        ).toString();

        var existing = transaction(
                DAILY_CHECK_IN,
                "25.00",
                "525.00",
                reference
        );

        when(repository.findTransaction(
                customerId,
                DAILY_CHECK_IN,
                reference
        )).thenReturn(Optional.of(existing));

        assertEquals(
                existing,
                service.claimDailyCheckIn(customerId)
        );

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldCreditQuizReward() {

        existingWallet("500.00");

        var expected = transaction(
                AI_QUIZ,
                "60.00",
                "560.00",
                "QUIZ-1"
        );

        when(repository.insertTransaction(
                customerId,
                AI_QUIZ,
                money("60.00"),
                money("560.00"),
                "QUIZ-1"
        )).thenReturn(expected);

        var actual = service.credit(
                customerId,
                money("60.00"),
                AI_QUIZ,
                "QUIZ-1"
        );

        assertEquals(expected, actual);

        verify(repository)
                .updateBalance(customerId, money("560.00"));
    }

    @Test
    void shouldDebitOrderAmount() {

        existingWallet("500.00");

        var expected = transaction(
                ORDER_PAYMENT,
                "250.00",
                "250.00",
                "ORDER-1"
        );

        when(repository.insertTransaction(
                customerId,
                ORDER_PAYMENT,
                money("250.00"),
                money("250.00"),
                "ORDER-1"
        )).thenReturn(expected);

        var actual = service.debit(
                customerId,
                money("250.00"),
                ORDER_PAYMENT,
                "ORDER-1"
        );

        assertEquals(expected, actual);

        verify(repository)
                .updateBalance(customerId, money("250.00"));
    }

    @Test
    void shouldRejectInsufficientBalance() {

        existingWallet("100.00");

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.debit(
                        customerId,
                        money("250.00"),
                        ORDER_PAYMENT,
                        "ORDER-1"
                )
        );

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldPreventDuplicateDebit() {

        existingWallet("250.00");

        var existing = transaction(
                ORDER_PAYMENT,
                "250.00",
                "250.00",
                "ORDER-1"
        );

        when(repository.findTransaction(
                customerId,
                ORDER_PAYMENT,
                "ORDER-1"
        )).thenReturn(Optional.of(existing));

        var result = service.debit(
                customerId,
                money("250.00"),
                ORDER_PAYMENT,
                "ORDER-1"
        );

        assertEquals(existing, result);

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldRejectReferenceReuseWithDifferentAmount() {

        existingWallet("250.00");

        var existing = transaction(
                ORDER_PAYMENT,
                "250.00",
                "250.00",
                "ORDER-1"
        );

        when(repository.findTransaction(
                customerId,
                ORDER_PAYMENT,
                "ORDER-1"
        )).thenReturn(Optional.of(existing));

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.debit(
                        customerId,
                        money("200.00"),
                        ORDER_PAYMENT,
                        "ORDER-1"
                )
        );

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldRejectInvalidTransactionReasons() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.credit(
                        customerId,
                        money("50.00"),
                        ORDER_PAYMENT,
                        "INVALID"
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.debit(
                        customerId,
                        money("50.00"),
                        WELCOME_BONUS,
                        "INVALID"
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.credit(
                        customerId,
                        money("50.00"),
                        null,
                        "INVALID"
                )
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectInvalidTransactionAmounts() {

        existingWallet("500.00");

        for (BigDecimal amount : List.of(
                money("0.00"),
                money("-1.00"),
                money("10.123"),
                money("100000000000000.00")
        )) {

            assertStatus(
                    HttpStatus.BAD_REQUEST,
                    () -> service.credit(
                            customerId,
                            amount,
                            AI_QUIZ,
                            "QUIZ-1"
                    )
            );
        }

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.credit(
                        customerId,
                        null,
                        AI_QUIZ,
                        "QUIZ-1"
                )
        );

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldRejectInvalidReferences() {

        existingWallet("500.00");

        for (String reference : List.of(
                "",
                "   ",
                "a".repeat(181)
        )) {

            assertStatus(
                    HttpStatus.BAD_REQUEST,
                    () -> service.credit(
                            customerId,
                            money("10.00"),
                            AI_QUIZ,
                            reference
                    )
            );
        }

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldRejectBalanceOverflow() {

        existingWallet("99999999999999.99");

        assertStatus(
                HttpStatus.CONFLICT,
                () -> service.credit(
                        customerId,
                        money("1.00"),
                        AI_QUIZ,
                        "QUIZ-1"
                )
        );

        verify(repository, never())
                .updateBalance(any(), any());
    }

    @Test
    void shouldPaginateTransactionHistory() {

        existingWallet("600.00");

        var first = transaction(
                WELCOME_BONUS,
                "500.00",
                "500.00",
                "WELCOME_V1"
        );

        var second = transaction(
                AI_QUIZ,
                "60.00",
                "560.00",
                "QUIZ-1"
        );

        var third = transaction(
                DAILY_CHECK_IN,
                "25.00",
                "585.00",
                "DAILY-1"
        );

        when(repository.findTransactions(
                customerId,
                3,
                0L
        )).thenReturn(List.of(first, second, third));

        var page = service.getTransactionHistory(
                customerId,
                0,
                2
        );

        assertEquals(2, page.transactions().size());

        assertEquals(0, page.page());

        assertTrue(page.hasMore());
    }

    @Test
    void shouldRejectInvalidPagination() {

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.getTransactionHistory(
                        customerId, -1, 20
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.getTransactionHistory(
                        customerId, 0, 101
                )
        );

        assertStatus(
                HttpStatus.BAD_REQUEST,
                () -> service.getTransactionHistory(
                        customerId, 10001, 10
                )
        );

        verifyNoInteractions(repository);
    }

    private void existingWallet(String balance) {

        when(repository.findBalanceForUpdate(customerId))
                .thenReturn(Optional.of(money(balance)));

        when(repository.findTransaction(
                customerId,
                WELCOME_BONUS,
                "WELCOME_V1"
        )).thenReturn(Optional.of(
                transaction(
                        WELCOME_BONUS,
                        "500.00",
                        "500.00",
                        "WELCOME_V1"
                )
        ));
    }

    private WalletRepository.WalletTransaction transaction(
            WalletTransactionReason reason,
            String amount,
            String balance,
            String reference
    ) {

        return new WalletRepository.WalletTransaction(
                UUID.randomUUID(),
                customerId,
                reason.getTransactionType(),
                reason,
                money(amount),
                money(balance),
                reference,
                Instant.now()
        );
    }

    private BigDecimal money(String value) {

        return new BigDecimal(value);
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