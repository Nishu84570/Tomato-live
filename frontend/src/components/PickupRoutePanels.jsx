import { useState } from "react";

import {
    ChefHat,
    Package,
    Clock3,
    CheckCheck,
    CircleCheck,
    MapPin,
    Navigation,
    Sparkles,
    RefreshCw,
    LoaderCircle,
    AlertCircle,
    ChevronLeft,
    ChevronRight,
} from "lucide-react";

import {
    useRestaurantPickups,
    useRiderPickupRoute,
    updateRestaurantPickup,
    collectRiderPickup,
} from "../api/pickupRoutes";

import {
    formatActorStatus,
    formatCountdown,
    remainingSeconds,
} from "../api/actors";

// ==========================================
// SHARED ERROR MESSAGE
// ==========================================

function PickupError({ message }) {

    if (!message) return null;

    return (
        <div className="actor-error" role="alert">
            <AlertCircle size={19} />
            <span>{message}</span>
        </div>
    );
}

// ==========================================
// RESTAURANT PICKUP CARD
// ==========================================

function KitchenPickupCard({
    pickup,
    now,
    busy,
    onStatus,
}) {

    const status = pickup.pickupStatus;

    const acceptedAt = Date.parse(
        pickup.acceptedAt || ""
    );

    const dueAt = Number.isFinite(acceptedAt)
        ? acceptedAt +
            Number(pickup.preparationSeconds || 0) * 1000
        : null;

    const remaining = dueAt === null
        ? null
        : Math.max(
            0,
            Math.ceil((dueAt - now) / 1000)
        );

    const items = Array.isArray(pickup.items)
        ? pickup.items
        : [];

    return (
        <article className="actor-order-card">

            <div className="actor-order-card-header">

                <div className="actor-order-symbol">
                    <ChefHat size={25} />
                </div>

                <div>
                    <h3>{pickup.restaurantName}</h3>

                    <span>
                        #{pickup.orderId.slice(0, 8).toUpperCase()}
                        {" · "}
                        Pickup {pickup.stopNo}
                    </span>
                </div>

                <span
                    className={`actor-state actor-state-${
                        status === "PREPARING"
                            ? "accepted"
                            : status === "COLLECTED"
                                ? "delivered"
                                : status.toLowerCase()
                    }`}
                >
                    {formatActorStatus(status)}
                </span>

            </div>

            <div className="actor-route-points">

                {items.map((item, index) => (

                    <div
                        key={
                            item.menuItemId ||
                            item.menu_item_id ||
                            index
                        }
                    >

                        <Package size={20} />

                        <div>

                            <strong>
                                {item.quantity ?? 1}
                                {" × "}
                                {
                                    item.name ||
                                    item.itemName ||
                                    item.item_name ||
                                    item.foodName ||
                                    "Food item"
                                }
                            </strong>

                            <span>
                                Assigned to this restaurant
                            </span>

                        </div>

                    </div>
                ))}

            </div>

            {pickup.autoManaged && (

                <div className="actor-automation-note">
                    <Sparkles size={17} />
                    Automatic kitchen workflow
                </div>

            )}

            {status === "PREPARING" && (

                <div className="actor-countdown">

                    <Clock3 size={22} />

                    <strong>
                        {remaining === null
                            ? "Preparing"
                            : remaining === 0
                                ? "Due"
                                : formatCountdown(remaining)}
                    </strong>

                    <span>Preparation remaining</span>

                </div>

            )}

            {!pickup.autoManaged &&
                status === "PENDING" && (

                    <button
                        type="button"
                        className="actor-primary-button"
                        disabled={busy}
                        onClick={() =>
                            onStatus(
                                pickup.orderId,
                                "ACCEPTED"
                            )
                        }
                    >
                        <CheckCheck size={18} />
                        Accept assigned food
                    </button>

                )}

            {!pickup.autoManaged &&
                status === "PREPARING" && (

                    <button
                        type="button"
                        className="actor-primary-button"
                        disabled={busy}
                        onClick={() =>
                            onStatus(
                                pickup.orderId,
                                "READY"
                            )
                        }
                    >
                        <ChefHat size={18} />
                        Mark food ready
                    </button>

                )}

            {status === "READY" && (

                <div className="actor-success-note">
                    <CheckCheck size={18} />
                    Food ready. Waiting for rider pickup.
                </div>

            )}

            {status === "COLLECTED" && (

                <div className="actor-success-note">
                    <CircleCheck size={18} />
                    Food collected by rider
                </div>

            )}

        </article>
    );
}

// ==========================================
// MULTI-RESTAURANT KITCHEN PANEL
// ==========================================

export function RestaurantPickupPanel({ now }) {

    const [page, setPage] = useState(0);

    const [filter, setFilter] = useState("ALL");

    const size = 30;

    const {
        data,
        loading,
        busy,
        error,
        actionError,
        refresh,
        runAction,
    } = useRestaurantPickups(page, size);

    const currentPage = data?.page === page;

    const pickups =
        currentPage && Array.isArray(data?.pickups)
            ? data.pickups
            : [];

    const visible = pickups.filter(
        pickup =>
            filter === "ALL" ||
            pickup.pickupStatus === filter
    );

    function handleStatus(orderId, status) {

        return runAction(signal =>
            updateRestaurantPickup(
                orderId,
                status,
                signal
            )
        );
    }

    return (
        <section>

            <div className="actor-section-header">

                <h2>Restaurant pickup orders</h2>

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

            </div>

            <PickupError message={error} />

            <PickupError message={actionError} />

            <div className="actor-filters">

                {[
                    ["ALL", "All pickups"],
                    ["PENDING", "Incoming"],
                    ["PREPARING", "Preparing"],
                    ["READY", "Ready"],
                    ["COLLECTED", "Collected"],
                ].map(([value, label]) => (

                    <button
                        key={value}
                        type="button"
                        className={filter === value ? "active" : ""}
                        aria-pressed={filter === value}
                        onClick={() => setFilter(value)}
                    >
                        {label}
                    </button>

                ))}

            </div>

            {!currentPage && loading ? (

                <div className="actor-empty">
                    <LoaderCircle
                        size={30}
                        className="actor-spin"
                    />
                    Loading restaurant pickups...
                </div>

            ) : visible.length === 0 ? (

                <div className="actor-empty">

                    <ChefHat size={40} />

                    <h3>No matching pickups</h3>

                    <p>
                        Food assigned to this restaurant
                        will appear here.
                    </p>

                </div>

            ) : (

                <div className="actor-order-grid">

                    {visible.map(pickup => (

                        <KitchenPickupCard
                            key={`${pickup.orderId}-${pickup.stopNo}`}
                            pickup={pickup}
                            now={now}
                            busy={busy || Boolean(error)}
                            onStatus={handleStatus}
                        />

                    ))}

                </div>

            )}

            <div className="actor-pagination">

                <button
                    type="button"
                    aria-label="Previous pickup page"
                    disabled={page === 0 || loading}
                    onClick={() =>
                        setPage(value => Math.max(0, value - 1))
                    }
                >
                    <ChevronLeft size={19} />
                </button>

                <span>Page {page + 1}</span>

                <button
                    type="button"
                    aria-label="Next pickup page"
                    disabled={
                        loading ||
                        !currentPage ||
                        pickups.length < size
                    }
                    onClick={() =>
                        setPage(value => value + 1)
                    }
                >
                    <ChevronRight size={19} />
                </button>

            </div>

        </section>
    );
}

// ==========================================
// RIDER PICKUP ROUTE PANEL
// ==========================================

export function RiderPickupPanel({
    order,
    autonomous,
    disabled,
    onCollected,
    children,
}) {

    const {
        data,
        loading,
        busy,
        error,
        actionError,
        refresh,
        runAction,
    } = useRiderPickupRoute(order.id);

    async function handleCollect(stopNo) {

        const success = await runAction(signal =>
            collectRiderPickup(
                order.id,
                stopNo,
                signal
            )
        );

        if (success) {
            onCollected?.();
        }
    }

    if (error) {

        return (
            <>
                <PickupError message={error} />

                <button
                    type="button"
                    className="actor-secondary-button"
                    disabled={loading}
                    onClick={refresh}
                >
                    <RefreshCw size={18} />
                    Retry pickup route
                </button>
            </>
        );
    }

    if (!data) {

        return (
            <div className="actor-waiting-note">

                <LoaderCircle
                    size={18}
                    className="actor-spin"
                />

                Loading pickup route...

            </div>
        );
    }

    const stops = Array.isArray(data.pickupStops)
        ? [...data.pickupStops].sort(
            (a, b) => a.stopNo - b.stopNo
        )
        : null;

    if (stops === null) {

        return (
            <PickupError
                message="Pickup route response is unavailable."
            />
        );
    }

    // Existing single-restaurant orders keep their old workflow.

    if (stops.length === 0 && Number(data.totalPickups) === 0) {
        return children;
    }

    if (stops.length === 0) {

        return (
            <PickupError
                message="Pickup stops could not be loaded."
            />
        );
    }

    const completed = stops.filter(
        stop => Boolean(stop.collectedAt)
    ).length;

    const percentage =
        Math.min(
            100,
            (completed / stops.length) * 100
        );

    const allCollected =
        completed === stops.length;

    return (
        <>

            <div className="actor-countdown">

                <MapPin size={23} />

                <strong>
                    {completed} / {stops.length}
                </strong>

                <span>Restaurant pickups completed</span>

                <div className="actor-capacity-track">

                    <div
                        style={{
                            width: `${percentage}%`,
                        }}
                    />

                </div>

            </div>

            <PickupError message={actionError} />

            <div className="actor-route-points">

                {stops.map(stop => {

                    const collected =
                        Boolean(stop.collectedAt);

                    const current =
                        stop.stopNo === data.currentStopNumber &&
                        !collected;

                    const ready =
                        Boolean(stop.readyAt);

                    return (

                        <div key={stop.stopNo}>

                            {collected
                                ? <CircleCheck
                                    size={21}
                                    color="#22c55e"
                                />
                                : current
                                    ? <Navigation
                                        size={21}
                                        color="#fb7185"
                                    />
                                    : <MapPin size={21} />
                            }

                            <div>

                                <strong>
                                    {stop.stopNo}. {stop.restaurantName}
                                </strong>

                                <span>
                                    {collected
                                        ? "Pickup completed"
                                        : current
                                            ? ready
                                                ? "Current pickup · Food ready"
                                                : "Current pickup · Preparing"
                                            : "Upcoming pickup"}
                                </span>

                                <span>
                                    {Number(stop.pickupLat).toFixed(4)}
                                    {", "}
                                    {Number(stop.pickupLng).toFixed(4)}
                                </span>

                                {current &&
                                    !autonomous &&
                                    ready &&
                                    order.status === "READY" && (

                                        <button
                                            type="button"
                                            className="actor-primary-button"
                                            disabled={disabled || busy}
                                            onClick={() =>
                                                handleCollect(stop.stopNo)
                                            }
                                        >
                                            <Package size={17} />
                                            Confirm this pickup
                                        </button>

                                    )}

                            </div>

                        </div>

                    );
                })}

            </div>

            {!allCollected && autonomous && (

                <div className="actor-automation-note">
                    <Sparkles size={17} />
                    Rider is following the restaurant pickup route
                </div>

            )}

            {allCollected && (

                <div className="actor-success-note">
                    <CircleCheck size={19} />
                    All food collected. Next stop: customer.
                </div>

            )}

            {allCollected &&
                order.status === "PICKED_UP" &&
                children}

        </>
    );
}