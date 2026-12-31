import SimulationOverviewPanel from "../components/SimulationOverviewPanel";
import { useState } from "react";

import {
    ChefHat,
    Clock3,
    Package,
    CheckCheck,
    RefreshCw,
    LoaderCircle,
    Sparkles,
    AlertCircle,
    ChevronLeft,
    ChevronRight,
    CreditCard,
    Layers3,
} from "lucide-react";

import {
    useActorWorkspace,
    useActorClock,
    updateActorOrderStatus,
    formatActorStatus,
    formatCountdown,
    remainingSeconds,
} from "../api/actors";

import { formatCoins } from "../api/checkout";

import {
    RestaurantPickupPanel,
} from "../components/PickupRoutePanels";

import "../styles/pages/ActorDashboard.css";
import "../styles/pages/ActorWorkspacePremium.css";

// ==========================================
// SINGLE RESTAURANT ORDER CARD
// ==========================================

function KitchenCard({
    entry,
    now,
    busy,
    onStatus,
}) {

    const { order, autoManaged } = entry;

    const remaining = remainingSeconds(
        order.preparation_due_at,
        now
    );

    const paid =
        order.payment_status === "SUCCEEDED";

    const cooking =
        order.status === "ACCEPTED";

    const ready =
        order.status === "READY";

    return (
        <article className="actor-order-card">

            <div className="actor-order-card-header">

                <div className="actor-order-symbol">
                    <ChefHat size={25} />
                </div>

                <div>

                    <h3>
                        {order.description || "Food order"}
                    </h3>

                    <span>
                        #{order.id.slice(0, 8).toUpperCase()}
                    </span>

                </div>

                <span
                    className={`actor-state actor-state-${order.status.toLowerCase()}`}
                >
                    {formatActorStatus(order.status)}
                </span>

            </div>

            <div className="actor-order-facts">

                <div>
                    <CreditCard size={21} />

                    <strong>
                        {formatActorStatus(
                            order.payment_status
                        )}
                    </strong>

                    <span>Payment</span>
                </div>

                <div>
                    <Package size={21} />

                    <strong>
                        {formatCoins(order.total)}
                    </strong>

                    <span>Order value</span>
                </div>

            </div>

            {autoManaged && (

                <div className="actor-automation-note">
                    <Sparkles size={17} />
                    Managed by the automatic kitchen workflow
                </div>

            )}

            {cooking && (

                <div className="actor-countdown">

                    <Clock3 size={23} />

                    <strong>
                        {remaining === null
                            ? "—"
                            : remaining === 0
                                ? "Due"
                                : formatCountdown(remaining)}
                    </strong>

                    <span>Estimated preparation remaining</span>

                </div>

            )}

            {!paid && order.status === "PLACED" && (

                <div className="actor-waiting-note">
                    Awaiting successful payment
                </div>

            )}

            {!autoManaged &&
                paid &&
                order.status === "PLACED" && (

                    <button
                        type="button"
                        className="actor-primary-button"
                        disabled={busy}
                        onClick={() =>
                            onStatus(order.id, "ACCEPTED")
                        }
                    >
                        <CheckCheck size={18} />
                        Accept order
                    </button>

                )}

            {!autoManaged && cooking && (

                <button
                    type="button"
                    className="actor-primary-button"
                    disabled={busy}
                    onClick={() =>
                        onStatus(order.id, "READY")
                    }
                >
                    <ChefHat size={18} />
                    Mark food ready
                </button>

            )}

            {ready && (

                <div className="actor-success-note">

                    <CheckCheck size={18} />

                    {order.rider_id
                        ? "Rider assigned. Awaiting pickup."
                        : "Waiting for automatic rider dispatch."}

                </div>

            )}

        </article>
    );
}

// ==========================================
// MAIN RESTAURANT WORKSPACE
// ==========================================

export default function RestaurantWorkspacePage() {

    const [page, setPage] = useState(0);

    const [filter, setFilter] = useState("ALL");

    const [workspaceTab, setWorkspaceTab] =
        useState("PICKUPS");

    const {
        data,
        loading,
        error,
        actionError,
        busy,
        refresh,
        runAction,
        clearActionError,
    } = useActorWorkspace("RESTAURANT", page);

    const now = useActorClock(data?.observedAt);

    const currentPage =
        data?.page === page;

    const entries =
        currentPage && Array.isArray(data?.orders)
            ? data.orders
            : [];

    const placed = entries.filter(
        ({ order }) =>
            order.status === "PLACED" &&
            order.payment_status === "SUCCEEDED"
    ).length;

    const preparing = entries.filter(
        ({ order }) =>
            order.status === "ACCEPTED"
    ).length;

    const ready = entries.filter(
        ({ order }) =>
            order.status === "READY"
    ).length;

    const visible = entries.filter(
        ({ order }) =>
            filter === "ALL" ||
            order.status === filter
    );

    function handleStatus(orderId, status) {

        return runAction(signal =>
            updateActorOrderStatus(
                orderId,
                status,
                signal
            )
        );
    }

    return (
        <main className="actor-dashboard actor-workspace-premium actor-workspace-kitchen">

            <header className="actor-page-header">

                <div>
                    <h1>Kitchen workspace</h1>

                    <p>
                        Manage orders, prepare food and
                        coordinate rider pickups.
                    </p>
                </div>

                <button
                    type="button"
                    className="actor-refresh-button"
                    disabled={loading}
                    onClick={refresh}
                >
                    <RefreshCw
                        size={17}
                        className={loading ? "actor-spin" : ""}
                    />
                    Refresh
                </button>

            </header>
            <SimulationOverviewPanel
                overview={data?.simulationOverview}
                mode="restaurant"
            />

            {error && (

                <div className="actor-error" role="alert">
                    <AlertCircle size={20} />
                    <span>{error}</span>
                </div>

            )}

            {actionError && (

                <div className="actor-error" role="alert">

                    <AlertCircle size={20} />

                    <span>{actionError}</span>

                    <button
                        type="button"
                        onClick={clearActionError}
                    >
                        Dismiss
                    </button>

                </div>

            )}

            {!data && loading ? (

                <div className="actor-empty" role="status">

                    <LoaderCircle
                        size={35}
                        className="actor-spin"
                    />

                    Loading kitchen...

                </div>

            ) : data && (

                <>

                    <div className="actor-profile-summary">

                        <div data-workspace-status={data.acceptingOrders ? "positive" : "negative"}>

                            <ChefHat size={23} />

                            <strong>
                                {data.acceptingOrders
                                    ? "Accepting"
                                    : "Not accepting"}
                            </strong>

                            <span>Restaurant availability</span>

                        </div>

                        <div>

                            <Sparkles size={23} />

                            <strong>
                                {data.autoManaged
                                    ? "Automatic"
                                    : "Manual"}
                            </strong>

                            <span>Kitchen configuration</span>

                        </div>

                        <div>

                            <Clock3 size={23} />

                            <strong>
                                {Math.ceil(
                                    data.defaultPreparationSeconds / 60
                                )} min
                            </strong>

                            <span>Default preparation</span>

                        </div>

                    </div>

                    {/* Restaurant workspace categories */}

                    <div className="actor-section-header actor-workspace-tabs">

                        <div className="actor-filters">

                            <button
                                type="button"
                                className={
                                    workspaceTab === "PICKUPS"
                                        ? "active"
                                        : ""
                                }
                                aria-pressed={
                                    workspaceTab === "PICKUPS"
                                }
                                onClick={() =>
                                    setWorkspaceTab("PICKUPS")
                                }
                            >
                                <Layers3 size={17} />
                                Restaurant pickups
                            </button>

                            <button
                                type="button"
                                className={
                                    workspaceTab === "DIRECT"
                                        ? "active"
                                        : ""
                                }
                                aria-pressed={
                                    workspaceTab === "DIRECT"
                                }
                                onClick={() =>
                                    setWorkspaceTab("DIRECT")
                                }
                            >
                                <Package size={17} />
                                Direct orders
                            </button>

                        </div>

                    </div>

                    {workspaceTab === "PICKUPS" ? (

                        data?.simulationOverview ? (
    <details className="sim-personal-queue">
        <summary>
            My restaurant pickup orders
        </summary>
        <RestaurantPickupPanel now={now} />
    </details>
) : (
    <RestaurantPickupPanel now={now} />
)

                    ) : (

                        <>

                            <section className="actor-kpi-grid">

                                <article className="actor-kpi">
                                    <Package size={27} />

                                    <strong>
                                        {currentPage ? placed : "—"}
                                    </strong>

                                    <h3>Paid incoming</h3>

                                    <span>Current page</span>
                                </article>

                                <article className="actor-kpi">
                                    <ChefHat size={27} />

                                    <strong>
                                        {currentPage ? preparing : "—"}
                                    </strong>

                                    <h3>Preparing</h3>

                                    <span>Current page</span>
                                </article>

                                <article className="actor-kpi">
                                    <CheckCheck size={27} />

                                    <strong>
                                        {currentPage ? ready : "—"}
                                    </strong>

                                    <h3>Food ready</h3>

                                    <span>Current page</span>
                                </article>

                            </section>

                            <div className="actor-section-header">

                                <h2>Direct kitchen orders</h2>

                                <div className="actor-filters">

                                    {[
                                        ["ALL", "All"],
                                        ["PLACED", "Incoming"],
                                        ["ACCEPTED", "Preparing"],
                                        ["READY", "Ready"],
                                    ].map(([value, label]) => (

                                        <button
                                            key={value}
                                            type="button"
                                            className={
                                                filter === value
                                                    ? "active"
                                                    : ""
                                            }
                                            aria-pressed={
                                                filter === value
                                            }
                                            onClick={() =>
                                                setFilter(value)
                                            }
                                        >
                                            {label}
                                        </button>

                                    ))}

                                </div>

                            </div>

                            {!currentPage ? (

                                <div className="actor-empty">

                                    <LoaderCircle
                                        size={28}
                                        className="actor-spin"
                                    />

                                    Loading orders...

                                </div>

                            ) : visible.length === 0 ? (

                                <div className="actor-empty">

                                    <ChefHat size={42} />

                                    <h3>No matching kitchen orders</h3>

                                    <p>
                                        Incoming direct orders
                                        will appear here.
                                    </p>

                                </div>

                            ) : (

                                <section className="actor-order-grid">

                                    {visible.map(entry => (

                                        <KitchenCard
                                            key={entry.order.id}
                                            entry={entry}
                                            now={now}
                                            busy={
                                                busy ||
                                                Boolean(error)
                                            }
                                            onStatus={handleStatus}
                                        />

                                    ))}

                                </section>

                            )}

                            <div className="actor-pagination">

                                <button
                                    type="button"
                                    aria-label="Previous page"
                                    disabled={page === 0 || loading}
                                    onClick={() =>
                                        setPage(previous => previous - 1)
                                    }
                                >
                                    <ChevronLeft size={19} />
                                </button>

                                <span>Page {page + 1}</span>

                                <button
                                    type="button"
                                    aria-label="Next page"
                                    disabled={
                                        !data.hasNext ||
                                        loading ||
                                        !currentPage
                                    }
                                    onClick={() =>
                                        setPage(previous => previous + 1)
                                    }
                                >
                                    <ChevronRight size={19} />
                                </button>

                            </div>

                        </>

                    )}

                </>

            )}

        </main>
    );
}