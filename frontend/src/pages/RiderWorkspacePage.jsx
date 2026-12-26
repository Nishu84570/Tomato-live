import {
    useEffect,
    useState,
} from "react";

import {
    Bike,
    Navigation,
    MapPin,
    Package,
    Clock3,
    RefreshCw,
    LoaderCircle,
    AlertCircle,
    ShieldCheck,
    Sparkles,
    CircleCheck,
    LocateFixed,
    Layers3,
    Check,
    X,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";

import { getApiError } from "../api/client";

import {
    useActorWorkspace,
    useActorClock,
    acceptRiderOffer,
    rejectRiderOffer,
    updateActorOrderStatus,
    sendRiderLocation,
    formatCountdown,
    formatActorStatus,
    remainingSeconds,
} from "../api/actors";

import {
    RiderPickupPanel,
} from "../components/PickupRoutePanels";

import "../styles/pages/ActorDashboard.css";
import "../styles/pages/ActorWorkspacePremium.css";

// ==========================================
// INCOMING OFFER CARD
// ==========================================

function RiderOfferCard({
    offer,
    now,
    disabled,
    onAccept,
    onReject,
}) {

    const remaining = remainingSeconds(
        offer.expires_at,
        now
    );

    const expired =
        remaining === null ||
        remaining <= 0 ||
        offer.status !== "PENDING";

    return (
        <article className="actor-order-card actor-offer-card">

            <div className="actor-order-card-header">

                <div className="actor-order-symbol">
                    <Package size={24} />
                </div>

                <div>

                    <h3>
                        {offer.description || "Delivery offer"}
                    </h3>

                    <span>
                        #{offer.order_id.slice(0, 8).toUpperCase()}
                    </span>

                </div>

            </div>

            <div
                className={`actor-countdown ${
                    expired
                        ? "actor-countdown-expired"
                        : ""
                }`}
            >

                <Clock3 size={24} />

                <strong>
                    {expired
                        ? "Expired"
                        : formatCountdown(remaining)}
                </strong>

                <span>Offer acceptance deadline</span>

                {!expired && (

                    <div className="actor-capacity-track">

                        <div
                            style={{
                                width: `${Math.min(
                                    100,
                                    remaining / 30 * 100
                                )}%`,
                            }}
                        />

                    </div>

                )}

            </div>

            <div className="actor-route-points">

                <div>

                    <MapPin size={19} />

                    <div>

                        <strong>Initial pickup location</strong>

                        <span>
                            {Number(offer.pickup_lat).toFixed(4)}
                            {", "}
                            {Number(offer.pickup_lng).toFixed(4)}
                        </span>

                    </div>

                </div>

                <div>

                    <Navigation size={19} />

                    <div>

                        <strong>Customer destination</strong>

                        <span>
                            {Number(offer.delivery_lat).toFixed(4)}
                            {", "}
                            {Number(offer.delivery_lng).toFixed(4)}
                        </span>

                    </div>

                </div>

            </div>

            <div className="actor-offer-actions">

                <button
                    type="button"
                    className="actor-secondary-button"
                    disabled={disabled || expired}
                    onClick={() =>
                        onReject(offer.offer_id)
                    }
                >
                    <X size={18} />
                    Reject
                </button>

                <button
                    type="button"
                    className="actor-primary-button"
                    disabled={disabled || expired}
                    onClick={() =>
                        onAccept(offer.offer_id)
                    }
                >
                    <Check size={18} />
                    Accept delivery
                </button>

            </div>

        </article>
    );
}

// ==========================================
// ORIGINAL DELIVERY ACTION
// ==========================================

function DeliveryAction({
    order,
    autonomous,
    disabled,
    onStatus,
}) {

    const pickedUp =
        order.status === "PICKED_UP";

    if (autonomous) {

        return (
            <div className="actor-automation-note">

                <Sparkles size={17} />

                Autonomous rider manages this delivery

            </div>
        );
    }

    if (
        order.status !== "READY" &&
        order.status !== "PICKED_UP"
    ) {
        return null;
    }

    function handleClick() {

        const confirmed = window.confirm(
            pickedUp
                ? "Confirm that the order has been delivered?"
                : "Confirm that the food has been picked up?"
        );

        if (!confirmed) return;

        onStatus(
            order.id,
            pickedUp
                ? "DELIVERED"
                : "PICKED_UP"
        );
    }

    return (
        <button
            type="button"
            className="actor-primary-button"
            disabled={disabled}
            onClick={handleClick}
        >

            {pickedUp
                ? <CircleCheck size={19} />
                : <Package size={19} />
            }

            {pickedUp
                ? "Confirm delivery"
                : "Confirm food pickup"}

        </button>
    );
}

// ==========================================
// ACTIVE DELIVERY CARD
// ==========================================

function ActiveDeliveryCard({
    order,
    autonomous,
    disabled,
    onStatus,
    onCollected,
}) {

    const pickedUp =
        order.status === "PICKED_UP";

    return (
        <article className="actor-order-card">

            <div className="actor-order-card-header">

                <div className="actor-order-symbol">
                    <Bike size={25} />
                </div>

                <div>

                    <h3>
                        {order.description || "Assigned delivery"}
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

            <RiderPickupPanel
                order={order}
                autonomous={autonomous}
                disabled={disabled}
                onCollected={onCollected}
            >

                <DeliveryAction
                    order={order}
                    autonomous={autonomous}
                    disabled={disabled}
                    onStatus={onStatus}
                />

            </RiderPickupPanel>

            <div className="actor-route-points">

                <div>

                    <Navigation
                        size={20}
                        color={pickedUp ? "#22c55e" : undefined}
                    />

                    <div>

                        <strong>
                            Customer destination
                        </strong>

                        <span>
                            {Number(order.delivery_lat).toFixed(4)}
                            {", "}
                            {Number(order.delivery_lng).toFixed(4)}
                        </span>

                    </div>

                </div>

            </div>

        </article>
    );
}

// ==========================================
// RIDER WORKSPACE
// ==========================================

function RiderWorkspace({ riderId }) {

    const {
        data,
        loading,
        error,
        actionError,
        busy,
        refresh,
        runAction,
        clearActionError,
    } = useActorWorkspace("RIDER");

    const [sharingLocation, setSharingLocation] =
        useState(false);

    const [gpsError, setGpsError] =
        useState("");

    const [lastPing, setLastPing] =
        useState(null);

    const autonomous =
        data?.autonomousMode === true;

    const canShare =
        Boolean(data) && !autonomous;

    const now =
        useActorClock(data?.observedAt);

    // ======================================
    // LIVE GPS LOCATION INGESTION
    // ======================================

    useEffect(() => {

        if (!sharingLocation || !canShare) {
            return;
        }

        const controller = new AbortController();

        let timer;

        function scheduleNext(startTime) {

            if (controller.signal.aborted) return;

            const delay = Math.max(
                250,
                5000 - (Date.now() - startTime)
            );

            timer = setTimeout(
                captureLocation,
                delay
            );
        }

        function captureLocation() {

            if (controller.signal.aborted) return;

            const startTime = Date.now();

            navigator.geolocation.getCurrentPosition(

                async position => {

                    if (controller.signal.aborted) return;

                    try {

                        const response =
                            await sendRiderLocation(
                                riderId,
                                position.coords.latitude,
                                position.coords.longitude,
                                controller.signal
                            );

                        if (!controller.signal.aborted) {

                            setLastPing(
                                response.lastSeen ??
                                Date.now()
                            );

                            setGpsError("");
                        }

                    } catch (exception) {

                        if (!controller.signal.aborted) {

                            setGpsError(
                                getApiError(exception) ||
                                "Location update failed."
                            );
                        }

                    } finally {

                        scheduleNext(startTime);
                    }
                },

                exception => {

                    if (controller.signal.aborted) return;

                    setGpsError(exception.message);

                    if (exception.code === 1) {

                        setSharingLocation(false);

                        return;
                    }

                    scheduleNext(startTime);
                },

                {
                    enableHighAccuracy: true,
                    timeout: 4000,
                    maximumAge: 4000,
                }
            );
        }

        captureLocation();

        return () => {

            controller.abort();

            clearTimeout(timer);
        };

    }, [sharingLocation, canShare, riderId]);

    useEffect(() => {

        if (autonomous) {
            setSharingLocation(false);
        }

    }, [autonomous]);

    // ======================================
    // WORKSPACE ACTIONS
    // ======================================

    function startGps() {

        if (!navigator.geolocation) {

            setGpsError(
                "Browser GPS is unavailable."
            );

            return;
        }

        setGpsError("");

        setSharingLocation(true);
    }

    function handleAccept(offerId) {

        return runAction(signal =>
            acceptRiderOffer(
                riderId,
                offerId,
                signal
            )
        );
    }

    function handleReject(offerId) {

        return runAction(signal =>
            rejectRiderOffer(
                riderId,
                offerId,
                signal
            )
        );
    }

    function handleDeliveryStatus(orderId, status) {

        return runAction(signal =>
            updateActorOrderStatus(
                orderId,
                status,
                signal
            )
        );
    }

    const offers =
        Array.isArray(data?.offers)
            ? data.offers
            : [];

    const deliveries =
        Array.isArray(data?.activeOrders)
            ? data.activeOrders
            : [];

    const utilization =
        data?.capacity > 0
            ? Math.min(
                100,
                Math.max(
                    0,
                    data.occupiedSlots /
                    data.capacity * 100
                )
            )
            : 0;

    // ======================================
    // WORKSPACE INTERFACE
    // ======================================

    return (
        <main className="actor-dashboard actor-workspace-premium actor-workspace-rider">

            <header className="actor-page-header">

                <div>

                    <h1>Rider workspace</h1>

                    <p>
                        Manage delivery offers, restaurant pickups
                        and live location.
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

                    Loading rider workspace...

                </div>

            ) : data && (

                <>

                    {/* RIDER KPI CARDS */}

                    <section className="actor-kpi-grid">

                        <article className="actor-kpi" data-workspace-status={data.online ? "positive" : "negative"}>

                            <Bike size={28} />

                            <strong>
                                {data.online
                                    ? "Online"
                                    : "Offline"}
                            </strong>

                            <h3>Rider connection</h3>

                            <span>
                                {data.available
                                    ? "Available for allocation"
                                    : "Unavailable"}
                            </span>

                        </article>

                        <article className="actor-kpi">

                            <Layers3 size={28} />

                            <strong>
                                {data.occupiedSlots}/{data.capacity}
                            </strong>

                            <h3>Reserved capacity</h3>

                            <div className="actor-capacity-track">

                                <div
                                    style={{
                                        width: `${utilization}%`,
                                    }}
                                />

                            </div>

                        </article>

                        <article className="actor-kpi" data-workspace-status={data.availableSlots > 0 ? "positive" : "warning"}>

                            <Package size={28} />

                            <strong>
                                {data.availableSlots}
                            </strong>

                            <h3>Free delivery slots</h3>

                            <span>
                                Based on backend reservations
                            </span>

                        </article>

                    </section>

                    {/* GPS LOCATION PANEL */}

                    <section className="actor-location-panel">

                        <div className="actor-location-icon">
                            <LocateFixed size={26} />
                        </div>

                        <div className="actor-location-info">

                            <h2>
                                {autonomous
                                    ? "Autonomous location"
                                    : "Live GPS location"}
                            </h2>

                            <p>
                                {data.location
                                    ? `${
                                        Number(data.location.lat)
                                            .toFixed(5)
                                    }, ${
                                        Number(data.location.lng)
                                            .toFixed(5)
                                    }`
                                    : "No location received yet"}
                            </p>

                            {lastPing && (

                                <span>

                                    Last GPS update:{" "}

                                    {new Date(lastPing)
                                        .toLocaleTimeString("en-IN")}

                                </span>

                            )}

                            {gpsError && (

                                <span className="actor-gps-error">
                                    {gpsError}
                                </span>

                            )}

                        </div>

                        {autonomous ? (

                            <div className="actor-mode-chip">

                                <Sparkles size={17} />

                                Simulation enabled

                            </div>

                        ) : (

                            <button
                                type="button"
                                className={
                                    sharingLocation
                                        ? "actor-secondary-button"
                                        : "actor-primary-button"
                                }
                                onClick={() =>
                                    sharingLocation
                                        ? setSharingLocation(false)
                                        : startGps()
                                }
                            >

                                <LocateFixed size={18} />

                                {sharingLocation
                                    ? "Stop sharing"
                                    : "Start GPS sharing"}

                            </button>

                        )}

                    </section>

                    {!autonomous && (

                        <p className="actor-location-disclosure">

                            GPS sharing sends your browser's
                            location approximately every five
                            seconds while this workspace is active.
                            Stopping sharing stops new updates.

                        </p>

                    )}

                    {/* INCOMING DELIVERY OFFERS */}

                    <div className="actor-section-header">

                        <h2>Incoming delivery offers</h2>

                        <span className="actor-count-label">
                            {offers.length} offers
                        </span>

                    </div>

                    {offers.length === 0 ? (

                        <div className="actor-empty">

                            <Bike size={42} />

                            <h3>No pending offers</h3>

                            <p>
                                Delivery requests will appear
                                when dispatch finds an eligible rider.
                            </p>

                        </div>

                    ) : (

                        <div className="actor-order-grid">

                            {offers.map(offer => (

                                <RiderOfferCard
                                    key={offer.offer_id}
                                    offer={offer}
                                    now={now}
                                    disabled={
                                        autonomous ||
                                        busy ||
                                        Boolean(error) ||
                                        !data.online ||
                                        !data.available
                                    }
                                    onAccept={handleAccept}
                                    onReject={handleReject}
                                />

                            ))}

                        </div>

                    )}

                    {autonomous && (

                        <div className="actor-automation-note">

                            <ShieldCheck size={17} />

                            Offers, restaurant pickups and delivery
                            movements are managed by the simulation.

                        </div>

                    )}

                    {/* ACTIVE MULTI-RESTAURANT DELIVERIES */}

                    <div className="actor-section-header">

                        <h2>Active deliveries</h2>

                        <span className="actor-count-label">

                            {deliveries.length}

                            {data.hasMoreOrders ? "+" : ""}

                            {" "}assigned

                        </span>

                    </div>

                    {deliveries.length === 0 ? (

                        <div className="actor-empty">

                            <Package size={40} />

                            <h3>No active deliveries</h3>

                            <p>
                                Accepted deliveries will appear here.
                            </p>

                        </div>

                    ) : (

                        <section className="actor-order-grid">

                            {deliveries.map(order => (

                                <ActiveDeliveryCard
                                    key={order.id}
                                    order={order}
                                    autonomous={autonomous}
                                    disabled={
                                        busy ||
                                        Boolean(error)
                                    }
                                    onStatus={handleDeliveryStatus}
                                    onCollected={refresh}
                                />

                            ))}

                        </section>

                    )}

                </>

            )}

        </main>
    );
}

// ==========================================
// AUTHENTICATED RIDER WORKSPACE
// ==========================================

export default function RiderWorkspacePage() {

    const { user } = useAuth();

    if (!user) {
        return null;
    }

    return (
        <RiderWorkspace
            key={user.id}
            riderId={user.id}
        />
    );
}