import FinanceAnalytics, { FinancePeriodSelector } from "../components/FinanceAnalytics";
import {
    useEffect,
    useState,
} from "react";

import {
    RefreshCw,
    LoaderCircle,
    Activity,
    AlertCircle,
    Search,
    X,
    ShieldCheck,
    Clock3,
    Package,
    Bike,
    CreditCard,
    CircleCheck,
    Pause,
    Play,
} from "lucide-react";

import { getApiError } from "../api/client";

import {
    getOperationsDashboard,
    getOrderDelay,
    formatNumber,
    formatDuration,
    formatOperationsLabel,
    formatOperationsTime,
} from "../api/operations";

import {
    OperationsKpis,
    OrderLifecycleChart,
    DispatchMonitor,
    DelayReasonChart,
    PaymentAnalytics,
    PlatformActors,
} from "../components/OperationsWidgets";

import "../styles/pages/AdminDashboard.css";
import "../styles/pages/AdminOperationsResponsive.css";

const REFRESH_INTERVAL = 10000;

function DashboardLoading() {
    return (
        <div
            className="admin-loading"
            role="status"
        >
            <LoaderCircle
                size={35}
                className="admin-spin"
            />

            <h3>Loading operations</h3>

            <p>
                Retrieving order and delivery metrics.
            </p>
        </div>
    );
}

function DelayInspector({
    orderId,
    onClose,
}) {
    const [result, setResult] =
        useState(null);

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");

    const [refresh, setRefresh] =
        useState(0);

    useEffect(() => {
        const controller =
            new AbortController();

        async function loadAssessment() {
            setLoading(true);
            setError("");

            try {
                const response = await getOrderDelay(
                    orderId,
                    controller.signal
                );

                if (!controller.signal.aborted) {
                    setResult(response);
                }
            } catch (exception) {
                if (!controller.signal.aborted) {
                    setError(
                        getApiError(exception) ||
                            "Could not classify order delay."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);
                }
            }
        }

        loadAssessment();

        return () => controller.abort();
    }, [orderId, refresh]);

    const facts = result?.facts;

    const delay = result?.delay;

    return (
        <section className="admin-inspector">
            <div className="admin-inspector-header">
                <div>
                    <h3>Order delay inspection</h3>

                    <code>{orderId}</code>
                </div>

                <button
                    type="button"
                    className="admin-icon-button"
                    aria-label="Close delay inspection"
                    onClick={onClose}
                >
                    <X size={20} />
                </button>
            </div>

            {loading ? (
                <div
                    className="admin-inspector-loading"
                    role="status"
                >
                    <LoaderCircle
                        size={24}
                        className="admin-spin"
                    />

                    Checking order facts...
                </div>
            ) : error ? (
                <div
                    className="admin-inline-error"
                    role="alert"
                >
                    <AlertCircle size={20} />

                    <span>{error}</span>

                    <button
                        type="button"
                        onClick={() =>
                            setRefresh(
                                (previous) =>
                                    previous + 1
                            )
                        }
                    >
                        Retry
                    </button>
                </div>
            ) : facts && delay ? (
                <>
                    <div className="admin-inspector-facts">
                        <div>
                            <Package size={22} />

                            <strong>
                                {formatOperationsLabel(
                                    facts.status
                                )}
                            </strong>

                            <span>Order status</span>
                        </div>

                        <div>
                            <CreditCard size={22} />

                            <strong>
                                {formatOperationsLabel(
                                    facts.paymentStatus
                                )}
                            </strong>

                            <span>Payment</span>
                        </div>

                        <div>
                            <Bike size={22} />

                            <strong>
                                {facts.riderAssigned
                                    ? facts.riderOnline === true
                                        ? "Online"
                                        : facts.riderOnline === false
                                            ? "Offline"
                                            : "Unknown"
                                    : "Unassigned"}
                            </strong>

                            <span>Rider status</span>
                        </div>

                        <div>
                            <Clock3 size={22} />

                            <strong>
                                {facts.etaMinutes != null &&
                                facts.etaMinutes >= 0
                                    ? `${facts.etaMinutes} min`
                                    : "Unavailable"}
                            </strong>

                            <span>Estimated arrival</span>
                        </div>
                    </div>

                    <div
                        className={`admin-assessment ${
                            delay.delayDetected
                                ? "admin-assessment-warning"
                                : "admin-assessment-normal"
                        }`}
                    >
                        {delay.delayDetected ? (
                            <AlertCircle size={24} />
                        ) : (
                            <ShieldCheck size={24} />
                        )}

                        <div>
                            <h4>
                                {formatOperationsLabel(
                                    delay.reason
                                )}
                            </h4>

                            <p>{delay.evidence}</p>
                        </div>
                    </div>

                    <div className="admin-inspector-meta">
                        <span>
                            Tool: {result.toolName}
                        </span>

                        <span>
                            Observed at{" "}
                            {formatOperationsTime(
                                delay.observedAt
                            )}
                        </span>

                        <button
                            type="button"
                            className="admin-text-button"
                            onClick={() =>
                                setRefresh(
                                    (previous) =>
                                        previous + 1
                                )
                            }
                        >
                            <RefreshCw size={13} />

                            Recheck
                        </button>
                    </div>
                </>
            ) : (
                <p>
                    No assessment was returned.
                </p>
            )}
        </section>
    );
}

function DelayedOrdersTable({ delays }) {
    const [search, setSearch] = useState("");

    const [selectedOrder, setSelectedOrder] =
        useState(null);

    const records = Array.isArray(
        delays.recentDelayedOrders
    )
        ? delays.recentDelayedOrders
        : [];

    const query = search
        .trim()
        .toLowerCase();

    const filtered = records.filter((order) =>
        [
            order.orderId,
            order.status,
            order.delayReason,
            formatOperationsLabel(
                order.delayReason
            ),
        ].some((value) =>
            String(value || "")
                .toLowerCase()
                .includes(query)
        )
    );

    return (
        <section className="operations-panel admin-delayed-panel">
            <div className="admin-table-heading">
                <div>
                    <h2>Delayed orders</h2>

                    <p>
                        Showing up to 30 most overdue orders
                    </p>
                </div>

                <label className="admin-search-box">
                    <Search size={17} />

                    <input
                        type="search"
                        value={search}
                        onChange={(event) =>
                            setSearch(event.target.value)
                        }
                        placeholder="Search delayed orders"
                        aria-label="Search delayed orders"
                    />
                </label>
            </div>

            {filtered.length === 0 ? (
                <div className="admin-no-delays">
                    {query ? (
                        <Search size={30} />
                    ) : (
                        <CircleCheck size={34} />
                    )}

                    <h3>
                        {query
                            ? "No matching orders"
                            : "No delayed orders found"}
                    </h3>

                    <p>
                        {query
                            ? "Try another order ID or reason."
                            : "No monitored orders currently match the configured delay rules."}
                    </p>
                </div>
            ) : (
                <>
                    <div className="admin-table-wrapper">
                        <table className="admin-orders-table">
                            <thead>
                                <tr>
                                    <th>Order ID</th>

                                    <th>Status</th>

                                    <th>Delay reason</th>

                                    <th>Overdue by</th>

                                    <th>Action</th>
                                </tr>
                            </thead>

                            <tbody>
                                {filtered.map((order) => (
                                    <tr
                                        key={order.orderId}
                                    >
                                        <td>
                                            <span
                                                className="admin-order-id"
                                                title={
                                                    order.orderId
                                                }
                                            >
                                                #
                                                {order.orderId
                                                    .slice(0, 8)
                                                    .toUpperCase()}
                                            </span>
                                        </td>

                                        <td>
                                            <span className="admin-order-state">
                                                {formatOperationsLabel(
                                                    order.status
                                                )}
                                            </span>
                                        </td>

                                        <td>
                                            {formatOperationsLabel(
                                                order.delayReason
                                            )}
                                        </td>

                                        <td>
                                            <span className="admin-delay-time">
                                                <Clock3
                                                    size={14}
                                                />

                                                {formatDuration(
                                                    order.delaySeconds
                                                )}
                                            </span>
                                        </td>

                                        <td>
                                            <button
                                                type="button"
                                                className="admin-inspect-button"
                                                onClick={() =>
                                                    setSelectedOrder(
                                                        order.orderId
                                                    )
                                                }
                                            >
                                                Inspect
                                            </button>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>

                    <p className="admin-table-footer">
                        {formatNumber(filtered.length)}
                        {" "}visible records out of{" "}
                        {formatNumber(delays.delayedOrders)}
                        {" "}detected delayed orders
                    </p>
                </>
            )}

            {selectedOrder && (
                <DelayInspector
                    key={selectedOrder}
                    orderId={selectedOrder}
                    onClose={() =>
                        setSelectedOrder(null)
                    }
                />
            )}
        </section>
    );
}

export default function AdminDashboard() {
    const [period, setPeriod] = useState(() => {
        try {
            const saved = localStorage.getItem("tomato_admin_period");

            return ["DAILY", "WEEKLY", "MONTHLY", "YEARLY"].includes(saved)
                ? saved
                : "MONTHLY";
        } catch {
            return "MONTHLY";
        }
    });
    const [dashboard, setDashboard] =
        useState(null);

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");

    const [autoRefresh, setAutoRefresh] =
        useState(true);

    const [refresh, setRefresh] =
        useState(0);

    useEffect(() => {
        const controller =
            new AbortController();

        let timer;

        async function loadDashboard() {
            if (controller.signal.aborted) {
                return;
            }

            setLoading(true);
            setError("");

            try {
                const result =
                    await getOperationsDashboard(
                        controller.signal,
                        period
                    );

                if (!controller.signal.aborted) {
                    setDashboard(result);
                }
            } catch (exception) {
                if (!controller.signal.aborted) {
                    setError(
                        getApiError(exception) ||
                            "Could not refresh operations data."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);

                    if (autoRefresh) {
                        timer = setTimeout(
                            loadDashboard,
                            REFRESH_INTERVAL
                        );
                    }
                }
            }
        }

        loadDashboard();

        return () => {
            controller.abort();

            clearTimeout(timer);
        };
    }, [autoRefresh, refresh, period]);

    return (
        <main className="admin-dashboard admin-operations-responsive">
            <header className="admin-page-header">
                <div>
                    <h1>Operations</h1>

                    <p>
                        Order activity by selected calendar period. Network capacity remains live.
                    </p>
                </div>

                <div className="admin-header-actions">
                    <div className="admin-refresh-status">
                        <span
                            className={
                                autoRefresh && !error
                                    ? "admin-live-dot"
                                    : "admin-paused-dot"
                            }
                        />

                        <span>
                            {autoRefresh
                                ? "Auto-refresh on"
                                : "Auto-refresh paused"}
                        </span>
                    </div>

                    <button
                        type="button"
                        className="admin-icon-button"
                        aria-label={
                            autoRefresh
                                ? "Pause automatic refresh"
                                : "Resume automatic refresh"
                        }
                        title={
                            autoRefresh
                                ? "Pause auto-refresh"
                                : "Resume auto-refresh"
                        }
                        onClick={() =>
                            setAutoRefresh(
                                (previous) => !previous
                            )
                        }
                    >
                        {autoRefresh ? (
                            <Pause size={17} />
                        ) : (
                            <Play size={17} />
                        )}
                    </button>

                    <button
                        type="button"
                        className="admin-refresh-button"
                        onClick={() =>
                            setRefresh(
                                (previous) => previous + 1
                            )
                        }
                        disabled={loading}
                    >
                        <RefreshCw
                            size={16}
                            className={
                                loading
                                    ? "admin-spin"
                                    : ""
                            }
                        />

                        Refresh
                    </button>
                </div>
            </header>

            <FinancePeriodSelector
                period={period}
                onChange={next => {
                    if (next !== period) {
                        setDashboard(null);
                        setLoading(true);
                        setError("");
                        try {
                            localStorage.setItem("tomato_admin_period", next);
                        } catch {
                            // Storage unavailable.
                        }

                        setPeriod(next);
                    }
                }}
            />

            <FinanceAnalytics
                refreshVersion={refresh}
                period={period}
            />

            {error && (
                <div
                    className="admin-inline-error"
                    role="alert"
                >
                    <AlertCircle size={21} />

                    <div>
                        <strong>
                            Could not update metrics
                        </strong>

                        <p>
                            {error}
                            {dashboard
                                ? " Showing the last successful snapshot."
                                : ""}
                        </p>
                    </div>

                    <button
                        type="button"
                        disabled={loading}
                        onClick={() =>
                            setRefresh(
                                (previous) =>
                                    previous + 1
                            )
                        }
                    >
                        Retry
                    </button>
                </div>
            )}

            {!dashboard ? (
                loading && <DashboardLoading />
            ) : (
                <>
                    <div className="admin-snapshot-info">
                        <Activity size={14} />

                        <span>
                            Last refreshed at{" "}
                            {formatOperationsTime(
                                dashboard.fetchedAt
                            )}
                        </span>

                        {loading && (
                            <LoaderCircle
                                size={13}
                                className="admin-spin"
                            />
                        )}
                    </div>

                    <OperationsKpis
                        overview={dashboard.overview}
                        dispatch={dashboard.dispatch}
                        delays={dashboard.delays}
                    />

                    <div className="admin-section-heading">
                        <h2>Delivery operations</h2>
                    </div>

                    <div className="admin-main-grid">
                        <OrderLifecycleChart
                            overview={dashboard.overview}
                        />

                        <DispatchMonitor
                            dispatch={dashboard.dispatch}
                        />
                    </div>

                    <div className="admin-section-heading">
                        <h2>Operational analytics</h2>
                    </div>

                    <div className="admin-analytics-grid">
                        <DelayReasonChart
                            delays={dashboard.delays}
                        />

                        <PaymentAnalytics
                            overview={dashboard.overview}
                        />
                    </div>

                    <div className="admin-section-heading">
                        <h2>Orders requiring attention</h2>
                    </div>

                    <DelayedOrdersTable
                        delays={dashboard.delays}
                    />

                    <div className="admin-section-heading">
                        <h2>Platform participants</h2>
                    </div>

                    <PlatformActors
                        overview={dashboard.overview}
                    />
                </>
            )}
        </main>
    );
}