package Tomato_live.wallet;

public enum WalletTransactionReason {

    WELCOME_BONUS(
            WalletTransactionType.CREDIT
    ),

    DAILY_CHECK_IN(
            WalletTransactionType.CREDIT
    ),

    AI_QUIZ(
            WalletTransactionType.CREDIT
    ),

    WEEKLY_CHALLENGE(
            WalletTransactionType.CREDIT
    ),

    ORDER_PAYMENT(
            WalletTransactionType.DEBIT
    ),

    ORDER_REFUND(
            WalletTransactionType.CREDIT
    ),

    DELIVERY_CASHBACK(
            WalletTransactionType.CREDIT
    );


    private final WalletTransactionType transactionType;


    WalletTransactionReason(
            WalletTransactionType transactionType
    ) {

        this.transactionType = transactionType;
    }


    public WalletTransactionType getTransactionType() {

        return transactionType;
    }
}