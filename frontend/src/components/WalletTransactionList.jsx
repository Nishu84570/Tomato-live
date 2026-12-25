import {
    useEffect,
    useState,
} from "react";

import {
    BrainCircuit,
    CalendarCheck,
    ChevronLeft,
    ChevronRight,
    Coins,
    Gift,
    LoaderCircle,
    ReceiptText,
    RefreshCw,
    ShoppingBag,
    Trophy,
} from "lucide-react";

import {
    getApiError,
} from "../api/client";

import {
    formatCoins,
} from "../api/checkout";

import {
    TRANSACTION_LABELS,
    fetchWalletTransactions,
    fetchCashbackStatus,
    formatTransactionDate,
} from "../api/wallet";

import "../styles/components/WalletTransactionList.css";

// Maximum transactions displayed on one page.

const PAGE_SIZE = 5;

const REASON_ICONS = {
    WELCOME_BONUS: Gift,
    DAILY_CHECK_IN: CalendarCheck,
    AI_QUIZ: BrainCircuit,
    WEEKLY_CHALLENGE: Trophy,
    ORDER_PAYMENT: ShoppingBag,
    ORDER_REFUND: ReceiptText,
    DELIVERY_CASHBACK: Coins,
};

function getErrorMessage(error) {

    const message = getApiError(error);

    return typeof message === "string"
        ? message
        : error?.message || "Unable to complete request.";
}

// =====================================================
// CASHBACK DETAILS
// =====================================================

function CashbackDetails({ orderId }) {

    const [cashback, setCashback] = useState(null);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");

    const [reload, setReload] = useState(0);

    useEffect(() => {

        const controller = new AbortController();

        setLoading(true);
        setError("");

        fetchCashbackStatus(
            orderId,
            controller.signal
        )

            .then(response => {

                if (!controller.signal.aborted) {
                    setCashback(response);
                }

            })

            .catch(exception => {

                if (!controller.signal.aborted) {
                    setError(getErrorMessage(exception));
                }

            })

            .finally(() => {

                if (!controller.signal.aborted) {
                    setLoading(false);
                }

            });

        return () => controller.abort();

    }, [orderId, reload]);

    return (
        <div className="wallet-cashback-details">

            {loading ? (

                <div className="wallet-cashback-loading">

                    <LoaderCircle
                        size={17}
                        className="wallet-tx-spin"
                    />

                    Checking cashback...

                </div>

            ) : error ? (

                <div>

                    <p>{error}</p>

                    <button
                        type="button"
                        className="wallet-tx-text-button"
                        onClick={() =>
                            setReload(value => value + 1)
                        }
                    >
                        Retry
                    </button>

                </div>

            ) : cashback && (

                <>

                    <div className="wallet-cashback-heading">

                        <Coins size={19} />

                        <strong>Cashback details</strong>

                    </div>

                    <div className="wallet-cashback-grid">

                        <div>

                            <span>Cashback status</span>

                            <strong>
                                {String(cashback.status)
                                    .replaceAll("_", " ")}
                            </strong>

                        </div>

                        <div>

                            <span>
                                {cashback.status === "CREDITED"
                                    ? "Credited amount"
                                    : "Estimated amount"}
                            </span>

                            <strong>
                                {formatCoins(cashback.amount)} TC
                            </strong>

                        </div>

                    </div>

                    <p>
                        {cashback.status === "CREDITED"
                            ? "This cashback has been credited to your wallet."
                            : "Cashback is subject to order eligibility and backend processing."}
                    </p>

                </>

            )}

        </div>
    );
}

// =====================================================
// TRANSACTION ROW
// =====================================================

function TransactionRow({ transaction }) {

    const [expanded, setExpanded] = useState(false);

    const credit =
        transaction.transactionType === "CREDIT";

    const Icon =
        REASON_ICONS[transaction.reason] || ReceiptText;

    const canCheckCashback =
        Boolean(transaction.referenceKey) &&
        [
            "ORDER_PAYMENT",
            "DELIVERY_CASHBACK",
        ].includes(transaction.reason);

    return (
        <article className="wallet-transaction">

            <div className="wallet-transaction-row">

                <div
                    className={`wallet-transaction-icon ${
                        credit ? "credit" : "debit"
                    }`}
                >

                    <Icon size={20} />

                </div>

                <div className="wallet-transaction-info">

                    <h3>
                        {TRANSACTION_LABELS[transaction.reason] ||
                            transaction.reason}
                    </h3>

                    <span>
                        {formatTransactionDate(
                            transaction.createdAt
                        )}
                    </span>

                    <small>
                        Ref:{" "}
                        {String(
                            transaction.referenceKey ||
                            transaction.id
                        ).slice(0, 16)}
                    </small>

                </div>

                <div className="wallet-transaction-amount">

                    <strong
                        className={credit ? "credit" : "debit"}
                    >
                        {credit ? "+" : "−"}
                        {formatCoins(transaction.amount)} TC
                    </strong>

                    <span>
                        Balance:{" "}
                        {formatCoins(transaction.balanceAfter)} TC
                    </span>

                </div>

            </div>

            {canCheckCashback && (

                <button
                    type="button"
                    className="wallet-tx-text-button"
                    aria-expanded={expanded}
                    onClick={() =>
                        setExpanded(value => !value)
                    }
                >

                    {expanded
                        ? "Hide cashback details"
                        : "View cashback details"}

                </button>

            )}

            {expanded && canCheckCashback && (

                <CashbackDetails
                    orderId={transaction.referenceKey}
                />

            )}

        </article>
    );
}

// =====================================================
// TRANSACTION HISTORY
// =====================================================

export default function WalletTransactionList({
    refreshVersion = 0,
}) {

    const [page, setPage] = useState(0);

    const [data, setData] = useState(null);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");

    const [filter, setFilter] = useState("ALL");

    const [reload, setReload] = useState(0);

    useEffect(() => {

        const controller = new AbortController();

        setLoading(true);
        setError("");

        fetchWalletTransactions(
            page,
            PAGE_SIZE,
            controller.signal
        )

            .then(response => {

                if (controller.signal.aborted) {
                    return;
                }

                if (
                    response.transactions.length === 0 &&
                    page > 0
                ) {

                    setPage(value => value - 1);

                    return;
                }

                setData(response);

            })

            .catch(exception => {

                if (!controller.signal.aborted) {
                    setError(getErrorMessage(exception));
                }

            })

            .finally(() => {

                if (!controller.signal.aborted) {
                    setLoading(false);
                }

            });

        return () => controller.abort();

    }, [page, refreshVersion, reload]);

    const hasPageData = data?.page === page;

    const transactions = hasPageData
        ? data.transactions
        : [];

    const visibleTransactions = transactions.filter(
        transaction =>
            filter === "ALL" ||
            transaction.transactionType === filter
    );

    function refreshHistory() {

        setPage(0);

        setReload(value => value + 1);
    }

    return (
        <section className="wallet-transaction-panel">

            {/* Animated heading */}

            <header className="wallet-history-heading">

                <h2>Transaction history</h2>

                <button
                    type="button"
                    className="wallet-history-refresh"
                    aria-label="Refresh transactions"
                    title="Refresh transactions"
                    disabled={loading}
                    onClick={refreshHistory}
                >

                    <RefreshCw
                        size={17}
                        className={
                            loading ? "wallet-tx-spin" : ""
                        }
                    />

                </button>

            </header>

            {/* Transaction filters */}

            <div
                className="wallet-transaction-filters"
                role="group"
                aria-label="Filter transactions on this page"
            >

                {[
                    ["ALL", "All"],
                    ["CREDIT", "Credits"],
                    ["DEBIT", "Debits"],
                ].map(([value, label]) => (

                    <button
                        key={value}
                        type="button"
                        className={
                            filter === value
                                ? "selected"
                                : ""
                        }
                        aria-pressed={filter === value}
                        onClick={() => setFilter(value)}
                    >

                        {label}

                    </button>

                ))}

            </div>

            {/* Error state */}

            {error && (

                <div
                    className="wallet-transaction-error"
                    role="alert"
                >
                    {error}
                </div>

            )}

            {/* Transaction content */}

            <div className="wallet-history-body">

                {loading && !hasPageData ? (

                    <div className="wallet-transaction-empty">

                        <LoaderCircle
                            size={32}
                            className="wallet-tx-spin"
                        />

                        <p>Loading transactions...</p>

                    </div>

                ) : !hasPageData && error ? (

                    <div className="wallet-transaction-empty">

                        <ReceiptText size={34} />

                        <h3>Could not load transactions</h3>

                        <button
                            type="button"
                            className="wallet-tx-text-button"
                            onClick={refreshHistory}
                        >
                            Retry
                        </button>

                    </div>

                ) : visibleTransactions.length === 0 ? (

                    <div className="wallet-transaction-empty">

                        <ReceiptText
                            size={39}
                            strokeWidth={1.5}
                        />

                        <h3>
                            {filter === "ALL"
                                ? "No transactions yet"
                                : "No matching transactions on this page"}
                        </h3>

                        {filter !== "ALL" && (

                            <button
                                type="button"
                                className="wallet-tx-text-button"
                                onClick={() => setFilter("ALL")}
                            >
                                Show all transactions
                            </button>

                        )}

                    </div>

                ) : (

                    <div className="wallet-transaction-list">

                        {visibleTransactions.map(transaction => (

                            <TransactionRow
                                key={transaction.id}
                                transaction={transaction}
                            />

                        ))}

                    </div>

                )}

            </div>

            {/* Pagination */}

            {hasPageData &&
                (page > 0 || data.hasMore) && (

                <nav
                    className="wallet-transaction-pagination"
                    aria-label="Transaction pagination"
                >

                    <button
                        type="button"
                        disabled={page === 0 || loading}
                        onClick={() =>
                            setPage(value => value - 1)
                        }
                    >

                        <ChevronLeft size={16} />

                        Previous

                    </button>

                    <span
                        className="wallet-page-number"
                        aria-live="polite"
                    >
                        Page {page + 1}
                    </span>

                    <button
                        type="button"
                        disabled={
                            !data.hasMore ||
                            loading ||
                            page >= 10000
                        }
                        onClick={() =>
                            setPage(value => value + 1)
                        }
                    >

                        Next

                        <ChevronRight size={16} />

                    </button>

                </nav>

            )}

        </section>
    );
}