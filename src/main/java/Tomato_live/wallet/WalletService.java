package Tomato_live.wallet;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.LocalDate;
import java.time.ZoneId;

import java.util.List;
import java.util.UUID;


@Service
public class WalletService {

    private static final BigDecimal WELCOME_BONUS =

            new BigDecimal("500.00");


    private static final BigDecimal DAILY_REWARD =

            new BigDecimal("25.00");


    private static final BigDecimal MAX_BALANCE =

            new BigDecimal("99999999999999.99");


    private static final ZoneId REWARD_ZONE =

            ZoneId.of("Asia/Kolkata");


    private final WalletRepository walletRepository;


    public WalletService(

            WalletRepository walletRepository

    ) {

        this.walletRepository = walletRepository;
    }


    // =====================================================
    // GET WALLET
    // =====================================================

    @Transactional
    public WalletResponse getWallet(UUID customerId) {

        BigDecimal balance = initializeAndLock(customerId);


        return new WalletResponse(

                customerId,

                balance,

                "TOMATO_COIN"
        );
    }


    // =====================================================
    // DAILY CHECK-IN
    // =====================================================

    @Transactional
    public WalletRepository.WalletTransaction
    claimDailyCheckIn(UUID customerId) {

        BigDecimal balance = initializeAndLock(customerId);


        LocalDate today =

                LocalDate.now(REWARD_ZONE);


        String referenceKey = today.toString();


        return applyLockedTransaction(

                customerId,

                balance,

                WalletTransactionReason.DAILY_CHECK_IN,

                DAILY_REWARD,

                referenceKey
        );
    }


    // =====================================================
    // INTERNAL CREDIT OPERATION
    // =====================================================

    @Transactional(propagation = Propagation.MANDATORY)
    public WalletRepository.WalletTransaction credit(

            UUID customerId,

            BigDecimal amount,

            WalletTransactionReason reason,

            String referenceKey

    ) {

        if (reason == null

                || reason.getTransactionType()

                != WalletTransactionType.CREDIT) {

            throw badRequest(

                    "Invalid credit transaction reason"
            );
        }


        BigDecimal balance = initializeAndLock(customerId);


        return applyLockedTransaction(

                customerId,

                balance,

                reason,

                amount,

                referenceKey
        );
    }


    // =====================================================
    // INTERNAL DEBIT OPERATION
    // =====================================================

    @Transactional(propagation = Propagation.MANDATORY)
    public WalletRepository.WalletTransaction debit(

            UUID customerId,

            BigDecimal amount,

            WalletTransactionReason reason,

            String referenceKey

    ) {

        if (reason == null

                || reason.getTransactionType()

                != WalletTransactionType.DEBIT) {

            throw badRequest(

                    "Invalid debit transaction reason"
            );
        }


        BigDecimal balance = initializeAndLock(customerId);


        return applyLockedTransaction(

                customerId,

                balance,

                reason,

                amount,

                referenceKey
        );
    }


    // =====================================================
    // INITIALIZE WALLET AND WELCOME BONUS
    // =====================================================

    private BigDecimal initializeAndLock(UUID customerId) {

        walletRepository.createWalletIfAbsent(customerId);


        BigDecimal balance = walletRepository

                .findBalanceForUpdate(customerId)

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.FORBIDDEN,

                                "Customer wallet is unavailable"
                        )
                );


        boolean welcomeBonusExists = walletRepository

                .findTransaction(

                        customerId,

                        WalletTransactionReason.WELCOME_BONUS,

                        "WELCOME_V1"
                )

                .isPresent();


        if (welcomeBonusExists) {

            return balance;
        }


        WalletRepository.WalletTransaction transaction =

                applyLockedTransaction(

                        customerId,

                        balance,

                        WalletTransactionReason.WELCOME_BONUS,

                        WELCOME_BONUS,

                        "WELCOME_V1"
                );


        return transaction.balanceAfter();
    }


    // =====================================================
    // ATOMIC WALLET TRANSACTION
    // =====================================================

    private WalletRepository.WalletTransaction
    applyLockedTransaction(

            UUID customerId,

            BigDecimal currentBalance,

            WalletTransactionReason reason,

            BigDecimal amount,

            String referenceKey

    ) {

        BigDecimal normalizedAmount =

                validateAmount(amount);


        String normalizedReference =

                validateReference(referenceKey);


        // Check whether the transaction already exists.

        var existing = walletRepository.findTransaction(

                customerId,

                reason,

                normalizedReference
        );


        if (existing.isPresent()) {

            WalletRepository.WalletTransaction transaction =

                    existing.get();


            if (transaction.amount()

                    .compareTo(normalizedAmount) != 0) {

                throw conflict(

                        "Transaction reference already used with a different amount"
                );
            }


            // Idempotent transaction replay.

            return transaction;
        }


        BigDecimal newBalance;


        if (reason.getTransactionType()

                == WalletTransactionType.CREDIT) {

            newBalance = currentBalance.add(

                    normalizedAmount
            );

        } else {

            // Reject spending more coins than available.

            if (currentBalance.compareTo(

                    normalizedAmount

            ) < 0) {

                throw conflict(

                        "Insufficient wallet balance"
                );
            }


            newBalance = currentBalance.subtract(

                    normalizedAmount
            );
        }


        if (newBalance.signum() < 0

                || newBalance.compareTo(MAX_BALANCE) > 0) {

            throw conflict(

                    "Wallet balance exceeds supported limits"
            );
        }


        // Update balance.

        walletRepository.updateBalance(

                customerId,

                newBalance
        );


        // Record immutable transaction history.

        return walletRepository.insertTransaction(

                customerId,

                reason,

                normalizedAmount,

                newBalance,

                normalizedReference
        );
    }


    // =====================================================
    // TRANSACTION HISTORY
    // =====================================================

    @Transactional
    public TransactionPage getTransactionHistory(

            UUID customerId,

            int page,

            int size

    ) {

        if (page < 0

                || page > 10000

                || size < 1

                || size > 100) {

            throw badRequest(

                    "Invalid pagination parameters"
            );
        }


        initializeAndLock(customerId);


        long offset = (long) page * size;


        // Retrieve one extra row to calculate hasMore.

        List<WalletRepository.WalletTransaction>
                transactions =

                walletRepository.findTransactions(

                        customerId,

                        size + 1,

                        offset
                );


        boolean hasMore = transactions.size() > size;


        if (hasMore) {

            transactions = transactions.subList(

                    0,

                    size
            );
        }


        return new TransactionPage(

                List.copyOf(transactions),

                page,

                size,

                hasMore
        );
    }


    // =====================================================
    // VALIDATE AMOUNT
    // =====================================================

    private BigDecimal validateAmount(BigDecimal amount) {

        if (amount == null || amount.signum() <= 0) {

            throw badRequest(

                    "Transaction amount must be positive"
            );
        }


        try {

            amount = amount.setScale(

                    2,

                    RoundingMode.UNNECESSARY
            );

        } catch (ArithmeticException exception) {

            throw badRequest(

                    "Amount can have at most two decimal places"
            );
        }


        if (amount.compareTo(MAX_BALANCE) > 0) {

            throw badRequest(

                    "Transaction amount exceeds supported limit"
            );
        }


        return amount;
    }


    // =====================================================
    // VALIDATE TRANSACTION REFERENCE
    // =====================================================

    private String validateReference(String referenceKey) {

        if (referenceKey == null

                || referenceKey.isBlank()

                || referenceKey.length() > 180) {

            throw badRequest(

                    "Invalid transaction reference"
            );
        }


        return referenceKey.strip();
    }


    private ResponseStatusException badRequest(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.BAD_REQUEST,

                message
        );
    }


    private ResponseStatusException conflict(

            String message

    ) {

        return new ResponseStatusException(

                HttpStatus.CONFLICT,

                message
        );
    }


    // =====================================================
    // RESPONSE RECORDS
    // =====================================================

    public record WalletResponse(

            UUID customerId,

            BigDecimal balance,

            String currency

    ) {
    }


    public record TransactionPage(

            List<WalletRepository.WalletTransaction>
                    transactions,

            int page,

            int size,

            boolean hasMore

    ) {
    }
}