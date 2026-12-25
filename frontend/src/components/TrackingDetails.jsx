import {
    useEffect,
    useRef,
    useState,
} from "react";

import { Link } from "react-router-dom";

import {
    ArrowRight,
    Check,
    CheckCircle2,
    ChefHat,
    Clock3,
    Gauge,
    LoaderCircle,
    LockKeyhole,
    MapPin,
    PackageCheck,
    ReceiptText,
    RefreshCw,
    ShieldCheck,
    Store,
    Bike,
    WifiOff,
    X,
    XCircle,
} from "lucide-react";

import {
    getDeliveryConfirmation,
    verifyDeliveryOtp,
    ETA_SOURCE_LABELS,
} from "../api/tracking";

import { getApiError } from "../api/client";

import {
    ORDER_STEPS,
    ORDER_LABELS,
    PAYMENT_LABELS,
    formatOrderDate,
} from "../api/orders";

import {
    formatRemainingTime,
    parseTrackingTime,
} from "../utils/trackingMetrics";

import useLiveTracking
    from "../hooks/useLiveTracking";

import TrackingMap
    from "./TrackingMap";

import PickupTimeline
    from "./PickupTimeline";

import "../styles/pages/TrackingPage.css";

import "../styles/pages/TrackingRefinement.css";

// ==========================================
// TRACKING CONFIGURATION
// ==========================================

const TRACKING_STAGES = [

    {
        status: "PLACED",
        label: "Order placed",
        Icon: ReceiptText,
    },

    {
        status: "ACCEPTED",
        label: "Preparing food",
        Icon: ChefHat,
    },

    {
        status: "READY",
        label: "Food ready",
        Icon: PackageCheck,
    },

    {
        status: "PICKED_UP",
        label: "On the way",
        Icon: Bike,
    },

    {
        status: "DELIVERED",
        label: "Delivered",
        Icon: CheckCircle2,
    },
];

// ==========================================
// STABLE DELIVERY COUNTDOWN
// ==========================================

function useStableCountdown(
    remainingSeconds,
    phase,
    stopped
) {

    const deadlineRef = useRef(null);

    const phaseRef = useRef(null);

    const [seconds, setSeconds] = useState(null);

    useEffect(() => {

        if (
            stopped ||
            !Number.isFinite(remainingSeconds)
        ) {

            deadlineRef.current = null;

            phaseRef.current = phase;

            setSeconds(null);

            return;
        }

        const now = performance.now();

        const proposedDeadline =
            now + Math.max(0, remainingSeconds) * 1000;

        const previousDeadline =
            deadlineRef.current;

        const changed =
            phaseRef.current !== phase;

        const correction =
            previousDeadline !== null &&
            Math.abs(
                proposedDeadline - previousDeadline
            ) > 10000;

        if (
            previousDeadline === null ||
            changed ||
            correction
        ) {

            deadlineRef.current =
                proposedDeadline;
        }

        phaseRef.current = phase;

        setSeconds(
            Math.max(
                0,
                Math.ceil(
                    (deadlineRef.current - now) / 1000
                )
            )
        );

    }, [remainingSeconds, phase, stopped]);

    useEffect(() => {

        if (stopped) return;

        const timer = setInterval(() => {

            if (deadlineRef.current === null) return;

            setSeconds(
                Math.max(
                    0,
                    Math.ceil(
                        (
                            deadlineRef.current -
                            performance.now()
                        ) / 1000
                    )
                )
            );

        }, 250);

        return () => clearInterval(timer);

    }, [stopped]);

    return stopped ? null : seconds;
}

// ==========================================
// TRACKING KPI CARD
// ==========================================

function TrackingKpi({
    Icon,
    label,
    value,
    detail,
    variant = "neutral",
    live = false,
    style,
}) {

    return (
        <article
            className={`tracking-kpi ${variant}`}
            style={style}
        >

            <div className="tracking-kpi-icon">

                <Icon size={25} strokeWidth={1.9} />

            </div>

            {live && (

                <div className="tracking-kpi-live">
                    <span />
                    Live
                </div>

            )}

            <span className="tracking-kpi-label">
                {label}
            </span>

            <strong
                className="tracking-kpi-value"
                style={{
                    fontSize:
                        variant === "partner"
                            ? "clamp(18px,1.5vw,25px)"
                            : undefined,
                }}
            >
                {value}
            </strong>

            {detail && <small>{detail}</small>}

        </article>
    );
}

// ==========================================
// RECEIVED PARCEL ACTION
// ==========================================

function ArrivalKpi({ onReceive }) {

    return (
        <article className="tracking-kpi arrival-action">

            <div className="tracking-kpi-icon">
                <PackageCheck size={28} />
            </div>

            <span className="arrival-indicator">
                <span />
                Rider has arrived
            </span>

            <button
                type="button"
                className="receive-parcel-button"
                onClick={onReceive}
            >
                Receive Your Parcel
                <ArrowRight size={18} />
            </button>

            <small>
                Confirm your delivery with OTP.
            </small>

        </article>
    );
}

function CompletedKpi() {

    return (
        <article className="tracking-kpi delivery-complete">

            <div className="tracking-kpi-icon">
                <CheckCircle2 size={29} />
            </div>

            <span className="tracking-kpi-label">
                Delivery status
            </span>

            <strong className="tracking-kpi-value">
                Completed
            </strong>

            <small>
                Your parcel has been received.
            </small>

        </article>
    );
}

// ==========================================
// ORDER PROGRESS
// ==========================================

function DeliveryTimeline({ snapshot, arrived }) {

    if (snapshot.status === "CANCELLED") {

        return (
            <div className="tracking-terminal-state cancelled">

                <XCircle size={35} />

                <h3>Order cancelled</h3>

                {snapshot.payment_status === "REFUNDED" && (

                    <p>
                        Your payment has been refunded.
                    </p>

                )}

            </div>
        );
    }

    const currentIndex =
        ORDER_STEPS.indexOf(snapshot.status);

    const delivered =
        snapshot.status === "DELIVERED";

    return (
        <div className="tracking-vertical-timeline">

            {TRACKING_STAGES.map((stage, index) => {

                const complete =
                    delivered || index < currentIndex;

                const current =
                    !delivered && index === currentIndex;

                const state =
                    complete
                        ? "complete"
                        : current
                            ? "current"
                            : "waiting";

                const Icon =
                    complete ? Check : stage.Icon;

                const awaitingOtp =
                    arrived && stage.status === "PICKED_UP";

                return (

                    <div
                        key={stage.status}
                        className={`tracking-timeline-item ${state}`}
                        aria-current={current ? "step" : undefined}
                    >

                        <span className="tracking-timeline-icon">
                            <Icon size={19} />
                        </span>

                        <div>

                            <strong>
                                {awaitingOtp
                                    ? "Rider has arrived"
                                    : stage.label}
                            </strong>

                            <span>
                                {complete

                                    ? "Completed"

                                    : awaitingOtp

                                        ? "Awaiting OTP confirmation"

                                        : current

                                            ? "Current stage"

                                            : "Pending"
                                }
                            </span>

                        </div>

                    </div>

                );
            })}

        </div>
    );
}

// ==========================================
// EXISTING DELIVERY OTP DIALOG
// ==========================================

function DeliveryOtpDialog({
    open,
    confirmation,
    orderId,
    onClose,
    onVerified,
}) {

    const dialogRef = useRef(null);

    const requestRef = useRef(null);

    const [otp, setOtp] = useState("");

    const [busy, setBusy] = useState(false);

    const [error, setError] = useState("");

    useEffect(() => {

        const dialog = dialogRef.current;

        if (!dialog) return;

        if (open && !dialog.open) {

            setOtp("");

            setError("");

            dialog.showModal();

        } else if (!open && dialog.open) {

            dialog.close();
        }

    }, [open]);

    useEffect(() => {

        return () => requestRef.current?.abort();

    }, []);

    async function handleVerify(event) {

        event.preventDefault();

        if (
            otp.length !== 6 ||
            busy ||
            !confirmation?.otp
        ) return;

        const controller = new AbortController();

        requestRef.current = controller;

        setBusy(true);

        setError("");

        try {

            const response = await verifyDeliveryOtp(
                orderId,
                otp,
                controller.signal
            );

            if (
                response?.verified &&
                response?.status === "DELIVERED"
            ) {

                onVerified(response);

                onClose();

            } else {

                setError(
                    "Delivery could not be confirmed. Try again."
                );
            }

        } catch (exception) {

            if (!controller.signal.aborted) {

                setError(getApiError(exception));

                setOtp("");
            }

        } finally {

            if (!controller.signal.aborted) {

                setBusy(false);
            }
        }
    }

    return (
        <dialog
            ref={dialogRef}
            className="delivery-otp-dialog"
            aria-labelledby="delivery-otp-title"
            onCancel={event => {

                event.preventDefault();

                if (!busy) onClose();
            }}
            onClick={event => {

                if (
                    event.target === dialogRef.current &&
                    !busy
                ) onClose();
            }}
        >

            <div className="delivery-otp-content">

                <div className="delivery-otp-hero">

                    <button
                        type="button"
                        className="delivery-otp-close"
                        aria-label="Close verification"
                        disabled={busy}
                        onClick={onClose}
                    >
                        <X size={21} />
                    </button>

                    <div className="delivery-otp-symbol">

                        <PackageCheck size={37} strokeWidth={1.7} />

                        <span>
                            <ShieldCheck size={17} />
                        </span>

                    </div>

                    <div className="delivery-otp-arrived">
                        <span />
                        Rider has arrived
                    </div>

                    <h2 id="delivery-otp-title">
                        Your food is here!
                    </h2>

                    <p>
                        Confirm that you have received your parcel.
                    </p>

                </div>

                <form
                    className="delivery-otp-body"
                    onSubmit={handleVerify}
                >

                    <div className="delivery-otp-description">

                        <div className="delivery-otp-lock">
                            <LockKeyhole size={22} />
                        </div>

                        <div>

                            <h3>Delivery verification</h3>

                            <p>
                                Enter the six-digit delivery code.
                            </p>

                        </div>

                    </div>

                    <div className="delivery-demo-code">

                        <span>Your demo delivery code</span>

                        {confirmation?.otp ? (

                            <strong>
                                {confirmation.otp}
                            </strong>

                        ) : (

                            <div className="delivery-code-loading">

                                <LoaderCircle
                                    size={18}
                                    className="tracking-spin"
                                />

                                Loading code...

                            </div>

                        )}

                        <small>
                            Order #{orderId.slice(0, 8).toUpperCase()}
                        </small>

                    </div>

                    <label
                        className="delivery-otp-label"
                        htmlFor="delivery-otp-input"
                    >
                        Enter verification code
                    </label>

                    <div className="delivery-otp-field">

                        <div
                            className="delivery-otp-boxes"
                            aria-hidden="true"
                        >

                            {Array.from(
                                { length: 6 },
                                (_, index) => (

                                    <span
                                        key={index}
                                        className={[
                                            "delivery-otp-digit",
                                            otp[index] ? "filled" : "",
                                            index === otp.length
                                                ? "active"
                                                : "",
                                        ].join(" ")}
                                    >

                                        {otp[index] || "·"}

                                    </span>

                                )
                            )}

                        </div>

                        <input
                            id="delivery-otp-input"
                            className="delivery-otp-input"
                            type="text"
                            inputMode="numeric"
                            autoComplete="one-time-code"
                            maxLength={6}
                            value={otp}
                            disabled={busy}
                            pattern="[0-9]{6}"
                            aria-invalid={Boolean(error)}
                            onChange={event => {

                                setOtp(
                                    event.target.value
                                        .replace(/\D/g, "")
                                        .slice(0, 6)
                                );

                                setError("");
                            }}
                            required
                        />

                    </div>

                    {error && (

                        <div
                            className="delivery-otp-error"
                            role="alert"
                        >
                            <XCircle size={18} />
                            {error}
                        </div>

                    )}

                    <button
                        type="submit"
                        className="delivery-otp-submit"
                        disabled={
                            otp.length !== 6 ||
                            busy ||
                            !confirmation?.otp
                        }
                    >

                        {busy

                            ? <LoaderCircle
                                size={19}
                                className="tracking-spin"
                            />

                            : <ShieldCheck size={19} />
                        }

                        {busy
                            ? "Verifying..."
                            : "Verify and confirm delivery"}

                    </button>

                </form>

            </div>

        </dialog>
    );
}

// ==========================================
// MAIN LIVE TRACKING DETAILS
// ==========================================

export default function TrackingDetails({ orderId }) {

    const {
        snapshot,
        connection,
        error,
        metrics,
        reconnect,
    } = useLiveTracking(orderId);

    const [confirmation, setConfirmation] =
        useState(null);

    const [otpOpen, setOtpOpen] =
        useState(false);

    const assigned =
        Boolean(snapshot?.rider_id);

    const delivered =
        snapshot?.status === "DELIVERED" ||
        (
            confirmation?.verified === true &&
            confirmation?.status === "DELIVERED"
        );

    const cancelled =
        snapshot?.status === "CANCELLED";

    const terminal =
        delivered || cancelled;

    const arrived =
        !terminal &&
        snapshot?.status === "PICKED_UP" &&
        (
            Boolean(snapshot?.arrived_at) ||
            snapshot?.eta_source === "AWAITING_CONFIRMATION" ||
            confirmation?.arrived === true
        );

    const pickupWaiting =
        !terminal &&
        !arrived &&
        snapshot?.pickup_waiting === true;

    const pickingUp =
        !terminal &&
        snapshot?.status === "READY" &&
        assigned;

    const delivering =
        !terminal &&
        !arrived &&
        snapshot?.status === "PICKED_UP";

    const activeJourney =
        pickingUp || delivering;

    const riderOnline =
        metrics?.riderOnline === true;

    const stops =
        Array.isArray(snapshot?.pickup_stops)

            ? snapshot.pickup_stops

            : [];

    const currentRestaurant =
        snapshot?.current_restaurant_name ||
        snapshot?.restaurant_name ||
        "Awaiting details";

    const riderName =
        snapshot?.rider_name ||
        confirmation?.riderName ||
        (
            assigned
                ? "Assigned rider"
                : "Not assigned"
        );

    // ======================================
    // DELIVERY CONFIRMATION POLLING
    // ======================================

    useEffect(() => {

        if (!assigned || terminal) return;

        const controller = new AbortController();

        let timer;

        async function loadConfirmation() {

            try {

                const response =
                    await getDeliveryConfirmation(
                        orderId,
                        controller.signal
                    );

                if (controller.signal.aborted) return;

                setConfirmation(previous => {

                    if (previous?.verified) return previous;

                    if (
                        previous?.arrived &&
                        !response?.arrived
                    ) return previous;

                    return response;
                });

                if (
                    response?.verified &&
                    response?.status === "DELIVERED"
                ) return;

            } catch (exception) {

                if (controller.signal.aborted) return;

                if ([401, 403, 404].includes(
                    exception?.response?.status
                )) return;
            }

            if (!controller.signal.aborted) {

                timer = setTimeout(
                    loadConfirmation,
                    delivering || arrived ? 1000 : 3000
                );
            }
        }

        loadConfirmation();

        return () => {

            controller.abort();

            clearTimeout(timer);
        };

    }, [orderId, assigned, terminal, delivering, arrived]);

    useEffect(() => {

        if (terminal) setOtpOpen(false);

    }, [terminal]);

    // ======================================
    // ETA, DISTANCE AND REAL RIDER SPEED
    // ======================================

    const countdown = useStableCountdown(

        metrics?.remainingSeconds ??
            snapshot?.eta_seconds,

        `${snapshot?.status}:${snapshot?.rider_id}:${
            snapshot?.current_stop_number ?? ""
        }`,

        !activeJourney || Boolean(metrics?.stale)
    );

    const distanceKm =
        delivered || arrived

            ? 0

            : activeJourney

                ? snapshot?.distance_remaining_km ??
                    metrics?.distanceKm ??
                    null

                : null;

    const speedKmh =
        delivered || arrived || pickupWaiting

            ? 0

            : activeJourney

                ? metrics?.stale
                    ? null
                    : metrics?.speedKmh ?? null

                : null;

    let estimatedTime = "—";

    if (cancelled) {

        estimatedTime = "Cancelled";

    } else if (activeJourney) {

        estimatedTime =
            countdown === null

                ? "Estimating..."

                : countdown <= 0

                    ? "Arriving..."

                    : formatRemainingTime(countdown);

    } else if (snapshot?.status === "READY") {

        estimatedTime = "Finding rider";

    } else if (snapshot?.status === "ACCEPTED") {

        estimatedTime = "Preparing";

    } else if (snapshot?.status === "PLACED") {

        estimatedTime = "Order placed";
    }

    let etaDetail =
        ETA_SOURCE_LABELS[snapshot?.eta_source] ||
        "Waiting for delivery update.";

    if (pickupWaiting) {

        etaDetail =
            "Includes current and remaining pickup waiting time.";

    } else if (pickingUp) {

        etaDetail =
            `Collecting your food from ${currentRestaurant}.`;

    } else if (delivered) {

        etaDetail = "Your delivery is complete.";

    } else if (arrived) {

        etaDetail =
            "Confirm your parcel using OTP.";

    } else if (metrics?.stale && activeJourney) {

        etaDetail = "Waiting for latest rider location.";
    }

    // ======================================
    // MAP SNAPSHOT
    // ======================================

    let displaySnapshot = snapshot;

    if (snapshot) {

        displaySnapshot = {
            ...snapshot,

            status: delivered

                ? "DELIVERED"

                : snapshot.status,

            rider_location:

                terminal

                    ? null

                    : snapshot.rider_location,
        };

        if (arrived && assigned) {

            displaySnapshot = {

                ...displaySnapshot,

                rider_location: {
                    ...snapshot.rider_location,
                    lat: snapshot.delivery.lat,
                    lng: snapshot.delivery.lng,
                },

                eta_seconds: 0,

                eta_minutes: 0,

                distance_remaining_km: 0,

                eta_source: "AWAITING_CONFIRMATION",
            };
        }
    }

    function handleVerified(response) {

        setConfirmation(response);

        setOtpOpen(false);

        reconnect();
    }

    const lastSeen =
        parseTrackingTime(
            snapshot?.rider_location?.last_seen
        );

    // ======================================
    // LIVE TRACKING UI
    // ======================================

    return (
        <main className="tracking-page">

            <div className="tracking-top-navigation">

                <Link
                    className="tracking-back"
                    to="/tracking"
                >

                    Select another order

                    <ArrowRight size={17} />

                </Link>

            </div>

            <header className="tracking-premium-heading">

                <h1>Track your delivery</h1>

            </header>

            {error && !terminal && !arrived && (

                <div className="tracking-error" role="status">

                    <WifiOff size={19} />

                    <span>{error}</span>

                    <button
                        type="button"
                        onClick={reconnect}
                    >
                        <RefreshCw size={15} />
                        Retry
                    </button>

                </div>

            )}

            {!displaySnapshot ? (

                <section className="tracking-card tracking-empty">

                    {connection === "error"

                        ? <WifiOff size={42} />

                        : <LoaderCircle
                            size={38}
                            className="tracking-spin"
                        />
                    }

                    <h2>

                        {connection === "error"

                            ? "Tracking unavailable"

                            : "Connecting to your order"}

                    </h2>

                    <p>
                        Waiting for the latest delivery information.
                    </p>

                </section>

            ) : (

                <>

                    {/* FOUR MAIN KPI CARDS */}

                    <section
                        className="tracking-kpi-grid"
                        style={{
                            gridTemplateColumns:
                                "repeat(auto-fit,minmax(min(100%,220px),1fr))",
                        }}
                    >

                        {delivered ? (

                            <CompletedKpi />

                        ) : arrived ? (

                            <ArrivalKpi
                                onReceive={() => setOtpOpen(true)}
                            />

                        ) : (

                            <TrackingKpi

                                Icon={cancelled ? XCircle : Clock3}

                                label="Estimated remaining time"

                                value={estimatedTime}

                                detail={etaDetail}

                                variant="orange"

                                live={
                                    activeJourney &&
                                    !metrics?.stale
                                }
                            />

                        )}

                        <TrackingKpi

                            Icon={Gauge}

                            label="Rider speed"

                            value={
                                Number.isFinite(speedKmh)

                                    ? `${speedKmh.toFixed(1)} km/h`

                                    : "—"
                            }

                            detail={

                                delivered

                                    ? "Journey completed"

                                    : pickupWaiting

                                        ? "Stopped to collect food"

                                        : arrived

                                            ? "Destination reached"

                                            : "Based on live location pings"
                            }

                            variant="purple"

                            live={activeJourney && riderOnline}
                        />

                        <TrackingKpi

                            Icon={MapPin}

                            label="Remaining distance"

                            value={
                                Number.isFinite(distanceKm)

                                    ? `${distanceKm.toFixed(2)} km`

                                    : "—"
                            }

                            detail={
                                pickupWaiting

                                    ? "Route paused for pickup"

                                    : "Estimated remaining route"
                            }

                            variant="blue"

                            live={activeJourney && riderOnline}
                        />

                        <TrackingKpi

                            Icon={Bike}

                            label="Your delivery partner"

                            value={riderName}

                            detail={
                                delivered

                                    ? "Delivery completed"

                                    : cancelled

                                        ? "Order cancelled"

                                        : pickupWaiting

                                            ? "Collecting food"

                                            : arrived

                                                ? "At your destination"

                                                : assigned

                                                    ? "Live delivery partner"

                                                    : "Finding delivery partner"
                            }

                            variant="partner"

                            style={{
                                "--kpi-color": "#22a06b",
                                "--kpi-soft": "#22a06b14",
                            }}

                            live={activeJourney && riderOnline}
                        />

                    </section>

                    {/* MAP AND RESTAURANT TIMELINE */}

                    <div className="tracking-layout">

                        <TrackingMap

                            snapshot={displaySnapshot}

                            stale={
                                activeJourney &&
                                Boolean(metrics?.stale)
                            }

                            riderOnline={riderOnline}

                            arrived={arrived}
                        />

                        <aside className="tracking-sidebar">

                            <section className="tracking-card">

                                <div className="tracking-section-heading">

                                    <h2>Order progress</h2>

                                    <span>

                                        {arrived

                                            ? "Rider arrived"

                                            : ORDER_LABELS[
                                                displaySnapshot.status
                                            ] || displaySnapshot.status}

                                    </span>

                                </div>

                                <DeliveryTimeline
                                    snapshot={displaySnapshot}
                                    arrived={arrived}
                                />

                            </section>

                            {stops.length > 0 && (

                                <PickupTimeline
                                    snapshot={displaySnapshot}
                                />

                            )}

                            <section className="tracking-card">

                                <div className="tracking-section-heading">

                                    <h2>Delivery details</h2>

                                </div>

                                <dl className="tracking-detail-list">

                                    <div>

                                        <dt>
                                            {stops.length > 1
                                                ? "Current restaurant"
                                                : "Restaurant"}
                                        </dt>

                                        <dd>

                                            {delivered || arrived

                                                ? "Food collected"

                                                : currentRestaurant}

                                        </dd>

                                    </div>

                                    <div>

                                        <dt>Payment</dt>

                                        <dd>

                                            {PAYMENT_LABELS[
                                                snapshot.payment_status
                                            ] || snapshot.payment_status}

                                        </dd>

                                    </div>

                                    <div>

                                        <dt>Delivery partner</dt>

                                        <dd>{riderName}</dd>

                                    </div>

                                    <div>

                                        <dt>Delivery status</dt>

                                        <dd>

                                            {delivered

                                                ? "Delivered"

                                                : arrived

                                                    ? "Awaiting confirmation"

                                                    : pickupWaiting

                                                        ? "Collecting food"

                                                        : ORDER_LABELS[
                                                            snapshot.status
                                                        ] || snapshot.status}

                                        </dd>

                                    </div>

                                    {arrived && snapshot.arrived_at && (

                                        <div>

                                            <dt>Arrived at</dt>

                                            <dd>
                                                {formatOrderDate(
                                                    snapshot.arrived_at
                                                )}
                                            </dd>

                                        </div>

                                    )}

                                    {activeJourney && lastSeen !== null && (

                                        <div>

                                            <dt>Last rider ping</dt>

                                            <dd>{formatOrderDate(lastSeen)}</dd>

                                        </div>

                                    )}

                                </dl>

                                <div className="tracking-estimate-note">

                                    {pickupWaiting

                                        ? <Store size={18} />

                                        : <Clock3 size={18} />
                                    }

                                    <span>{etaDetail}</span>

                                </div>

                            </section>

                        </aside>

                    </div>

                </>

            )}

            <DeliveryOtpDialog

                open={otpOpen && arrived}

                confirmation={confirmation}

                orderId={orderId}

                onClose={() => setOtpOpen(false)}

                onVerified={handleVerified}
            />

        </main>
    );
}