import api from "./client";

export const TRANSACTION_LABELS = {

    WELCOME_BONUS: "Welcome bonus",

    DAILY_CHECK_IN: "Daily check-in",

    AI_QUIZ: "AI quiz reward",

    WEEKLY_CHALLENGE: "Weekly challenge",

    ORDER_PAYMENT: "Food order payment",

    ORDER_REFUND: "Order refund",

    DELIVERY_CASHBACK: "Delivery cashback"
};

export async function fetchWallet(signal) {

    const response = await api.get(
        "/wallet",
        { signal }
    );

    return response.data;
}

export async function claimDailyReward() {

    const response = await api.post(
        "/wallet/daily-check-in"
    );

    return response.data;
}

export async function fetchWalletTransactions(
    page = 0,
    size = 12,
    signal
) {

    const response = await api.get(
        "/wallet/transactions",

        {
            params: {
                page,
                size
            },

            signal
        }
    );

    const data = response.data;

    if (!Array.isArray(data?.transactions)) {

        throw new Error(
            "Invalid wallet transaction response."
        );
    }

    return {

        transactions: data.transactions,

        page: Number(data.page),

        size: Number(data.size),

        hasMore: Boolean(data.hasMore)
    };
}

export async function fetchWeeklyReward(signal) {

    const response = await api.get(
        "/rewards/weekly",
        { signal }
    );

    return response.data;
}

export async function claimWeeklyReward() {

    const response = await api.post(
        "/rewards/weekly/claim"
    );

    return response.data;
}

export async function fetchCashbackStatus(
    orderId,
    signal
) {

    const response = await api.get(
        `/rewards/cashback/${encodeURIComponent(orderId)}`,

        { signal }
    );

    return response.data;
}

export function formatTransactionDate(value) {

    if (!value) {
        return "Not available";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {

        return "Not available";
    }

    return new Intl.DateTimeFormat(
        "en-IN",
        {
            day: "numeric",
            month: "short",
            year: "numeric",
            hour: "numeric",
            minute: "2-digit",
            timeZone: "Asia/Kolkata"
        }
    ).format(date);
}

export function getIndianDateKey() {

    const parts = new Intl.DateTimeFormat(
        "en-CA",
        {
            timeZone: "Asia/Kolkata",
            year: "numeric",
            month: "2-digit",
            day: "2-digit"
        }
    ).formatToParts(new Date());

    const values = Object.fromEntries(
        parts.map(part => [
            part.type,
            part.value
        ])
    );

    return `${values.year}-${values.month}-${values.day}`;
}

export function getTransactionTotals(transactions) {

    let credited = 0;

    let debited = 0;

    for (const transaction of transactions) {

        const amount = Math.round(
            Number(transaction.amount) * 100
        );

        if (!Number.isFinite(amount)) continue;

        if (transaction.transactionType === "CREDIT") {

            credited += amount;

        } else if (
            transaction.transactionType === "DEBIT"
        ) {

            debited += amount;
        }
    }

    return {

        credited: credited / 100,

        debited: debited / 100
    };
}