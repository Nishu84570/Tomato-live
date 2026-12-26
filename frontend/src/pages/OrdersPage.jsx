import {
    useEffect,
    useMemo,
    useRef,
    useState,
} from "react";

import { Link } from "react-router-dom";

import {
    ArrowRight,
    Bike,
    CheckCircle2,
    ChevronLeft,
    ChevronRight,
    ClipboardList,
    LoaderCircle,
    PackageOpen,
    RefreshCw,
    Search,
    X,
} from "lucide-react";

import { getApiError } from "../api/client";

import {
    getOrderHistory,
    getOrderDetails,
    cancelOrder,
    hideOrder,
    isTerminalOrder,
    canCancelOrder,
    canPayOrder,
} from "../api/orders";

import {
    getDeliveryConfirmation,
} from "../api/tracking";

import {
    payWithWallet,
    formatCoins,
} from "../api/checkout";

import { useCart } from "../context/CartContext";

import OrderCard from "../components/OrderCard";

import OrdersCartTab from "../components/OrdersCartTab";

import OrdersHistoryTabs, {
    useOrdersHistoryTab,
} from "../components/OrdersHistoryTabs";

import "../styles/pages/OrdersPage.css";
import "../styles/pages/OrdersPremium.css";
import "../styles/pages/OrdersReceive.css";


const PAGE_SIZE = 12;

const REFRESH_INTERVAL = 10000;


function errorMessage(error) {

    const message = getApiError(error);

    return typeof message === "string"

        ? message

        : error?.message || "Something went wrong.";

}


// =====================================================
// CONFIRMATION DIALOG
// =====================================================

function ConfirmationDialog({
    action,
    busy,
    onClose,
    onConfirm,
}) {

    const dialogRef = useRef(null);


    useEffect(() => {

        const dialog = dialogRef.current;

        if (dialog && !dialog.open) {

            dialog.showModal();

        }

        return () => {

            if (dialog?.open) {

                dialog.close();

            }

        };

    }, []);


    const descriptions = {

        cancel: {

            title: "Cancel this order?",

            text:
                "If eligible, your payment will be refunded to your wallet.",

            button: "Cancel order",

        },

        hide: {

            title: "Hide this order?",

            text:
                "Your order and payment records will remain saved.",

            button: "Hide order",

        },

        pay: {

            title: "Confirm payment",

            text:
                `${formatCoins(action.order.total)} TC will be deducted from your Tomato Wallet.`,

            button: "Confirm payment",

        },

    };


    const content =
        descriptions[action.type];


    return (
        <dialog
            ref={dialogRef}
            className="orders-confirm-dialog"
            onCancel={event => {

                event.preventDefault();

                if (!busy) {

                    onClose();

                }

            }}
        >

            <div className="orders-dialog-header">

                <h2>{content.title}</h2>


                <button
                    type="button"
                    disabled={busy}
                    aria-label="Close"
                    onClick={onClose}
                >

                    <X size={19} />

                </button>

            </div>


            <p>{content.text}</p>


            <div className="orders-dialog-reference">

                #{action.order.id.slice(0, 8).toUpperCase()}

            </div>


            <div className="orders-dialog-actions">

                <button
                    type="button"
                    className="orders-secondary-button"
                    disabled={busy}
                    onClick={onClose}
                >

                    Go back

                </button>


                <button
                    type="button"
                    className={`orders-confirm-button ${
                        action.type === "pay"
                            ? "positive"
                            : ""
                    }`}
                    disabled={busy}
                    onClick={onConfirm}
                >

                    {busy && (

                        <LoaderCircle
                            size={17}
                            className="orders-spin"
                        />

                    )}


                    {busy
                        ? "Processing..."
                        : content.button}

                </button>

            </div>

        </dialog>
    );

}


// =====================================================
// KPI COMPONENT
// =====================================================

function DashboardKpi({
    Icon,
    label,
    value,
    variant,
}) {

    return (
        <div className={`orders-kpi ${variant}`}>

            <div className="orders-kpi-icon">

                <Icon
                    size={24}
                    strokeWidth={1.8}
                />

            </div>


            <strong key={String(value)}>

                {value}

            </strong>


            <span>{label}</span>

        </div>
    );

}


// =====================================================
// MAIN ORDERS PAGE
// =====================================================

export default function OrdersPage() {

    const {
        cartCount,
        pendingCheckout,
        clearCheckout,
        completeCheckout,
    } = useCart();


    const [page, setPage] = useState(0);

    const [data, setData] = useState(null);

    const [confirmations, setConfirmations] =
        useState({});


    const [loading, setLoading] =
        useState(true);

    const [refreshing, setRefreshing] =
        useState(false);


    const [filter, setFilter] =
        useOrdersHistoryTab();


    const [search, setSearch] = useState("");

    const [error, setError] = useState("");

    const [notice, setNotice] = useState("");


    const [reload, setReload] = useState(0);

    const [action, setAction] = useState(null);

    const [busy, setBusy] = useState(false);


    const actionLock = useRef(false);


    const hasPageData =
        data?.page === page;


    const isCartTab =
        filter === "cart";


    // =================================================
    // LOAD ORDER HISTORY
    // =================================================

    useEffect(() => {

        if (busy || action) return;


        const controller =
            new AbortController();

        let disposed = false;

        let timer;


        async function loadOrders(initial) {

            if (disposed) return;


            if (!initial && document.hidden) {

                timer = setTimeout(
                    () => loadOrders(false),
                    REFRESH_INTERVAL
                );

                return;

            }


            if (initial) {

                setLoading(true);

            } else {

                setRefreshing(true);

            }


            try {

                const response = await getOrderHistory(
                    page,
                    PAGE_SIZE,
                    controller.signal
                );


                if (disposed) return;


                const lastPage = Math.max(
                    0,
                    response.totalPages - 1
                );


                if (page > lastPage) {

                    setPage(lastPage);

                    return;

                }


                // Only picked-up and paid orders need
                // delivery confirmation polling.

                const pickedUpOrders =
                    response.orders.filter(
                        order =>
                            order.status === "PICKED_UP" &&
                            order.payment_status === "SUCCEEDED"
                    );


                const entries = await Promise.all(

                    pickedUpOrders.map(async order => {

                        try {

                            const confirmation =
                                await getDeliveryConfirmation(
                                    order.id,
                                    controller.signal
                                );


                            return [

                                order.id,

                                {
                                    arrived:
                                        confirmation?.arrived === true,

                                    verified:
                                        confirmation?.verified === true,

                                    status:
                                        confirmation?.status,
                                    expiresAt: confirmation?.expiresAt,
                                    expiredAt: confirmation?.expiredAt,
                                    deadlinePassed: confirmation?.deadlinePassed,
                                    serverNow: confirmation?.serverNow,
                                    cancellationReason: confirmation?.cancellationReason,
                                },

                            ];

                        } catch {

                            return [
                                order.id,
                                null,
                            ];

                        }

                    })

                );


                if (disposed) return;


                const latestConfirmations =
                    Object.fromEntries(entries);


                const confirmedOrders =
                    response.orders.map(order => {

                        const confirmation =
                            latestConfirmations[order.id];


                        if (confirmation?.status === "CANCELLED") {
                            return {
                                ...order,
                                status: "CANCELLED",
                                cancellation_reason: confirmation.cancellationReason || order.cancellation_reason,
                            };
                        }

                        if (
                            confirmation?.verified === true &&
                            confirmation?.status === "DELIVERED"
                        ) {

                            return {

                                ...order,

                                status: "DELIVERED",

                            };

                        }

                        return order;

                    });


                setData({

                    ...response,

                    orders: confirmedOrders,

                });


                setConfirmations(previous => {

                    const next = {};


                    for (const [id, result] of entries) {

                        if (result) {

                            next[id] = result;

                        } else if (previous[id]) {

                            next[id] = previous[id];

                        }

                    }


                    return next;

                });


                setError("");

            } catch (exception) {

                if (!disposed) {

                    setError(
                        errorMessage(exception)
                    );

                }

            } finally {

                if (!disposed) {

                    setLoading(false);

                    setRefreshing(false);


                    timer = setTimeout(
                        () => loadOrders(false),
                        REFRESH_INTERVAL
                    );

                }

            }

        }


        function refreshOnFocus() {

            if (!document.hidden) {

                clearTimeout(timer);

                setReload(value => value + 1);

            }

        }


        document.addEventListener(
            "visibilitychange",
            refreshOnFocus
        );


        loadOrders(true);


        return () => {

            disposed = true;

            clearTimeout(timer);

            controller.abort();


            document.removeEventListener(
                "visibilitychange",
                refreshOnFocus
            );

        };

    }, [
        page,
        reload,
        busy,
        action,
    ]);


    // =================================================
    // KPI COUNTERS
    // =================================================

    const orders = useMemo(
        () => hasPageData ? data.orders : [],
        [data, hasPageData]
    );


    const activeCount = orders.filter(
        order => !isTerminalOrder(order)
    ).length;


    const deliveredCount = orders.filter(
        order => order.status === "DELIVERED"
    ).length;


    // =================================================
    // SEPARATE ORDER CATEGORIES
    // =================================================

    const visibleOrders = useMemo(() => {

        const query =
            search.trim().toLowerCase();


        if (filter === "cart") {

            return [];

        }


        return orders.filter(order => {

            // Active Orders

            if (
                filter === "active" &&
                isTerminalOrder(order)
            ) {

                return false;

            }


            // Past Orders contains delivered orders only.

            if (
                filter === "past" &&
                order.status !== "DELIVERED"
            ) {

                return false;

            }


            // Cancelled Orders has a separate category.

            if (
                filter === "cancelled" &&
                order.status !== "CANCELLED"
            ) {

                return false;

            }


            if (!query) return true;


            const receiveLabel =
                confirmations[order.id]?.arrived &&
                order.status === "PICKED_UP"
                    ? "Receive order"
                    : "";


            return [

                order.id,

                order.description,

                order.status,

                order.payment_status,

                receiveLabel,

            ].some(value =>

                String(value || "")
                    .toLowerCase()
                    .includes(query)

            );

        });

    }, [
        orders,
        filter,
        search,
        confirmations,
    ]);


    // =================================================
    // CONFIRMED DELIVERY
    // =================================================

    function handleReceived(orderId, result) {

        if (
            result?.verified !== true ||
            result?.status !== "DELIVERED"
        ) {

            return;

        }


        setData(previous => {

            if (!previous) return previous;


            return {

                ...previous,

                orders: previous.orders.map(order =>

                    order.id === orderId

                        ? {
                            ...order,
                            status: "DELIVERED",
                        }

                        : order

                ),

            };

        });


        setConfirmations(previous => {

            const next = { ...previous };

            delete next[orderId];

            return next;

        });


        setNotice(
            "Order received successfully. Delivery completed."
        );


        // Reload final server-authoritative order data.

        setReload(value => value + 1);

    }


    // =================================================
    // ORDER ACTION CONFIRMATION
    // =================================================

    function askConfirmation(type, order) {

        if (actionLock.current) return;

        setNotice("");

        setAction({
            type,
            order,
        });

    }


    async function confirmAction() {

        if (
            !action ||
            actionLock.current
        ) {

            return;

        }


        actionLock.current = true;

        setBusy(true);

        setNotice("");

        setError("");


        try {

            const latestOrder =
                await getOrderDetails(action.order.id);


            const matchesPending =
                pendingCheckout?.order?.id ===
                latestOrder.id;


            // CANCEL ORDER

            if (action.type === "cancel") {

                if (latestOrder.status !== "CANCELLED") {

                    if (!canCancelOrder(latestOrder)) {

                        throw new Error(
                            "This order can no longer be cancelled."
                        );

                    }


                    const cancelled = await cancelOrder(
                        latestOrder.id
                    );


                    if (cancelled.status !== "CANCELLED") {

                        throw new Error(
                            "Cancellation was not confirmed."
                        );

                    }


                    setNotice(

                        cancelled.payment_status === "REFUNDED"

                            ? "Order cancelled and payment refunded."

                            : "Order cancelled successfully."

                    );

                } else {

                    setNotice(
                        "Order was already cancelled."
                    );

                }


                if (matchesPending) {

                    clearCheckout();

                }

            }


            // HIDE ORDER

            if (action.type === "hide") {

                if (!isTerminalOrder(latestOrder)) {

                    throw new Error(
                        "Only completed or cancelled orders can be hidden."
                    );

                }


                await hideOrder(
                    latestOrder.id
                );


                if (
                    matchesPending &&
                    latestOrder.status === "CANCELLED"
                ) {

                    clearCheckout();

                }


                setNotice(
                    "Order hidden from your history."
                );

            }


            // PAY WITH WALLET

            if (action.type === "pay") {

                if (
                    latestOrder.status === "CANCELLED" ||
                    latestOrder.payment_status === "REFUNDED"
                ) {

                    throw new Error(
                        "This order is no longer payable."
                    );

                }


                if (
                    Number(latestOrder.total) !==
                    Number(action.order.total)
                ) {

                    throw new Error(
                        "Order total has changed. Review it again."
                    );

                }


                if (
                    latestOrder.payment_status !== "SUCCEEDED"
                ) {

                    if (!canPayOrder(latestOrder)) {

                        throw new Error(
                            "Order is not eligible for payment."
                        );

                    }


                    const payment = await payWithWallet(
                        latestOrder.id
                    );


                    if (
                        payment.payment_status !== "SUCCEEDED"
                    ) {

                        throw new Error(
                            "Payment could not be confirmed."
                        );

                    }


                    setNotice(
                        "Wallet payment successful."
                    );

                } else {

                    setNotice(
                        "Payment was already successful."
                    );

                }


                if (matchesPending) {

                    completeCheckout();

                }

            }

        } catch (exception) {

            setNotice("");

            setError(
                errorMessage(exception)
            );

        } finally {

            actionLock.current = false;

            setBusy(false);

            setAction(null);

            setReload(value => value + 1);

        }

    }


    function refreshOrders() {

        if (busy || action) return;

        setNotice("");

        setReload(value => value + 1);

    }


    // =================================================
    // EMPTY STATE TEXT
    // =================================================

    function getEmptyHeading() {

        if (orders.length === 0) {

            return "No orders yet";

        }


        switch (filter) {

            case "active":

                return "No matching active orders";

            case "past":

                return "No matching delivered orders";

            case "cancelled":

                return "No matching cancelled orders";

            default:

                return "No matching orders";

        }

    }


    // =================================================
    // PAGE UI
    // =================================================

    return (
        <main className="orders-page">


            <header className="orders-page-header">

                <h1>My orders</h1>


                <button
                    type="button"
                    className="orders-secondary-button"
                    onClick={refreshOrders}
                    disabled={
                        busy ||
                        loading ||
                        refreshing
                    }
                >

                    <RefreshCw
                        size={16}
                        className={
                            loading || refreshing
                                ? "orders-spin"
                                : ""
                        }
                    />

                    Refresh

                </button>

            </header>


            <div className="orders-workspace">

                <div className="orders-main-panel">


                    {/* SUMMARY KPI CARDS */}

                    <section
                        className="orders-kpi-grid"
                        aria-label="Order summary"
                    >

                        <DashboardKpi
                            Icon={ClipboardList}
                            label="Total orders"
                            value={
                                hasPageData
                                    ? data.totalElements
                                    : "-"
                            }
                            variant="orange"
                        />


                        <DashboardKpi
                            Icon={Bike}
                            label="Active · This page"
                            value={
                                hasPageData
                                    ? activeCount
                                    : "-"
                            }
                            variant="blue"
                        />


                        <DashboardKpi
                            Icon={CheckCircle2}
                            label="Delivered · This page"
                            value={
                                hasPageData
                                    ? deliveredCount
                                    : "-"
                            }
                            variant="green"
                        />

                    </section>


                    {/* FIVE PERSISTENT TABS */}

                    <OrdersHistoryTabs
                        filter={filter}
                        cartCount={cartCount}
                        onChange={value => {

                            setSearch("");

                            setFilter(value);

                        }}
                    />


                    {/* SEPARATE CART TAB */}

                    {isCartTab ? (

                        <OrdersCartTab />

                    ) : (

                        <>


                            {/* SEARCH BAR */}

                            <div className="orders-toolbar orders-search-toolbar">

                                <label className="orders-search">

                                    <Search size={18} />


                                    <input
                                        type="search"
                                        aria-label="Search orders"
                                        placeholder="Search this page..."
                                        value={search}
                                        onChange={event =>
                                            setSearch(
                                                event.target.value
                                            )
                                        }
                                    />


                                    {search && (

                                        <button
                                            type="button"
                                            aria-label="Clear search"
                                            onClick={() => setSearch("")}
                                        >

                                            <X size={16} />

                                        </button>

                                    )}

                                </label>

                            </div>


                            {/* NOTIFICATIONS */}

                            {notice && (

                                <div
                                    className="orders-notice"
                                    role="status"
                                >

                                    <CheckCircle2 size={19} />

                                    {notice}

                                </div>

                            )}


                            {error && (

                                <div
                                    className="orders-error"
                                    role="alert"
                                >

                                    {error}

                                </div>

                            )}


                            {/* ORDER HISTORY */}

                            {loading && !hasPageData ? (

                                <div className="orders-loading-list">

                                    {[0, 1, 2].map(index => (

                                        <div
                                            className="orders-loading-card"
                                            key={index}
                                        >

                                            <div />

                                            <span />

                                            <span />

                                            <div />

                                        </div>

                                    ))}

                                </div>

                            ) : !hasPageData && error ? (

                                <div className="orders-empty">

                                    <PackageOpen size={42} />


                                    <h2>

                                        Could not load orders

                                    </h2>


                                    <button
                                        className="orders-secondary-button"
                                        onClick={refreshOrders}
                                    >

                                        Retry

                                    </button>

                                </div>

                            ) : visibleOrders.length === 0 ? (

                                <div className="orders-empty">

                                    <PackageOpen
                                        size={48}
                                        strokeWidth={1.4}
                                    />


                                    <h2>

                                        {getEmptyHeading()}

                                    </h2>


                                    {orders.length === 0 ? (

                                        <Link
                                            className="orders-browse-button"
                                            to="/"
                                        >

                                            Discover food

                                            <ArrowRight size={16} />

                                        </Link>

                                    ) : (

                                        <button
                                            className="orders-secondary-button"
                                            onClick={() => {

                                                setFilter("all");

                                                setSearch("");

                                            }}
                                        >

                                            Clear filters

                                        </button>

                                    )}

                                </div>

                            ) : (

                                <section className="orders-card-list">

                                    {visibleOrders.map(order => (

                                        <OrderCard
                                            key={order.id}
                                            order={order}
                                            confirmation={
                                                confirmations[order.id]
                                            }
                                            busy={busy}
                                            onReceived={handleReceived}
                                            onCancel={value =>
                                                askConfirmation(
                                                    "cancel",
                                                    value
                                                )
                                            }
                                            onHide={value =>
                                                askConfirmation(
                                                    "hide",
                                                    value
                                                )
                                            }
                                            onPay={value =>
                                                askConfirmation(
                                                    "pay",
                                                    value
                                                )
                                            }
                                        />

                                    ))}

                                </section>

                            )}


                            {/* PAGINATION */}

                            {hasPageData &&
                                data.totalPages > 1 && (

                                <nav
                                    className="orders-pagination"
                                    aria-label="Order history pagination"
                                >

                                    <button
                                        className="orders-secondary-button"
                                        disabled={
                                            page === 0 ||
                                            loading ||
                                            busy
                                        }
                                        onClick={() =>
                                            setPage(value => value - 1)
                                        }
                                    >

                                        <ChevronLeft size={17} />

                                        Previous

                                    </button>


                                    <span>

                                        Page {page + 1} of {data.totalPages}

                                    </span>


                                    <button
                                        className="orders-secondary-button"
                                        disabled={
                                            page + 1 >= data.totalPages ||
                                            loading ||
                                            busy
                                        }
                                        onClick={() =>
                                            setPage(value => value + 1)
                                        }
                                    >

                                        Next

                                        <ChevronRight size={17} />

                                    </button>

                                </nav>

                            )}

                        </>

                    )}

                </div>

            </div>


            {action && (

                <ConfirmationDialog
                    action={action}
                    busy={busy}
                    onClose={() => setAction(null)}
                    onConfirm={confirmAction}
                />

            )}

        </main>
    );

}