import {
    useEffect,
    useId,
    useRef,
    useState,
} from "react";

import { Link } from "react-router-dom";

import {
    Bike,
    Check,
    ChefHat,
    ChevronRight,
    ClipboardList,
    Clock3,
    Flag,
    MapPin,
    PackageCheck,
    ReceiptText,
    ShoppingBag,
    Trash2,
    Wallet,
    X,
    XCircle,
} from "lucide-react";

import { formatCoins } from "../api/checkout";

import {
    ORDER_STEPS,
    ORDER_LABELS,
    PAYMENT_LABELS,
    isTerminalOrder,
    canCancelOrder,
    canPayOrder,
    formatOrderDate,
    getOrderStatusMessage,
} from "../api/orders";

import { ReceiptDialog } from "../pages/CheckoutPage";

import OrderReceiveAction from "./OrderReceiveAction";
import { useDeliveryConfirmationCountdown, formatConfirmationTime } from "../hooks/useDeliveryConfirmationCountdown";
import "../styles/pages/TrackingRefinement.css";

import "../styles/components/OrderCard.css";


// =====================================================
// ORDER TIMELINE CONFIGURATION
// =====================================================

const TIMELINE = [
    {
        status: "PLACED",
        label: "Placed",
        Icon: ReceiptText,
        timestamp: "created_at",
    },
    {
        status: "ACCEPTED",
        label: "Preparing",
        Icon: ChefHat,
        timestamp: "accepted_at",
    },
    {
        status: "READY",
        label: "Ready",
        Icon: PackageCheck,
        timestamp: "ready_at",
    },
    {
        status: "PICKED_UP",
        label: "On the way",
        Icon: Bike,
        timestamp: "picked_up_at",
    },
    {
        status: "DELIVERED",
        label: "Delivered",
        Icon: Flag,
        timestamp: "delivered_at",
    },
];


// =====================================================
// ORDER TIMELINE
// =====================================================

function OrderTimeline({
    order,
    arrived = false,
}) {

    const currentIndex =
        ORDER_STEPS.indexOf(order.status);


    if (order.status === "CANCELLED") {

        return (
            <div className="order-cancelled-state">

                <XCircle size={21} />

                <div>

                    <strong>Order cancelled</strong>
                    {order.cancellation_reason === "CUSTOMER_UNAVAILABLE" && (
                        <span>Delivery confirmation timed out. No simulated payment refund was issued.</span>
                    )}

                    {order.cancelled_at && (

                        <span>

                            {formatOrderDate(
                                order.cancelled_at
                            )}

                        </span>

                    )}

                </div>

            </div>
        );

    }


    return (
        <div
            className="order-timeline"
            aria-label="Delivery progress"
        >

            {TIMELINE.map((step, index) => {

                const completed =
                    index < currentIndex ||
                    order.status === "DELIVERED";

                const current =
                    index === currentIndex &&
                    order.status !== "DELIVERED";

                const awaitingConfirmation =
                    arrived &&
                    step.status === "DELIVERED";

                const Icon = completed
                    ? Check
                    : awaitingConfirmation
                        ? PackageCheck
                        : step.Icon;


                return (
                    <div
                        key={step.status}
                        className={`order-timeline-step ${
                            completed
                                ? "completed"
                                : current
                                    ? "current"
                                    : "waiting"
                        } ${
                            awaitingConfirmation
                                ? "awaiting-confirmation"
                                : ""
                        }`}
                        aria-current={
                            current ? "step" : undefined
                        }
                    >

                        {index < TIMELINE.length - 1 && (

                            <span
                                className={`order-timeline-line ${
                                    index < currentIndex
                                        ? "completed-line"
                                        : ""
                                }`}
                            />

                        )}


                        <div className="order-step-icon">

                            <Icon size={18} />

                        </div>


                        <span className="order-step-label">

                            {awaitingConfirmation
                                ? "Receive order"
                                : arrived &&
                                    step.status === "PICKED_UP"
                                    ? "Arrived"
                                    : step.label}

                        </span>

                    </div>
                );

            })}

        </div>
    );

}


// =====================================================
// PAYMENT BADGE
// =====================================================

function PaymentBadge({ order }) {

    const paymentClass =
        order.payment_status === "SUCCEEDED"
            ? "paid"
            : order.payment_status === "REFUNDED"
                ? "refunded"
                : "pending";


    return (
        <span
            className={`order-payment-badge ${paymentClass}`}
        >

            {PAYMENT_LABELS[order.payment_status]
                || order.payment_status}

        </span>
    );

}


// =====================================================
// ORDER STATUS BADGE
// =====================================================

function StatusBadge({
    order,
    arrived = false,
}) {

    return (
        <span
            className={`order-status-badge ${
                arrived
                    ? "status-awaiting-confirmation"
                    : `status-${order.status.toLowerCase()}`
            }`}
        >

            <span className="order-status-dot" />

            {arrived
                ? "Receive Order"
                : ORDER_LABELS[order.status]
                    || order.status}

        </span>
    );

}


// =====================================================
// ORDER DETAILS POPUP
// =====================================================

function OrderDetailsDialog({
    order,
    arrived,
    onClose,
    onReceipt,
}) {

    const dialogRef = useRef(null);

    const titleId = useId();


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


    const events = [

        ...TIMELINE.map(step => ({
            label: step.label,
            time: order[step.timestamp],
        })),

        {
            label: "Payment received",
            time: order.paid_at,
        },

        {
            label: "Rider assigned",
            time: order.assigned_at,
        },

        {
            label: "Rider arrived",
            time: order.arrived_at,
        },

        {
            label: "Cancelled",
            time: order.cancelled_at,
        },

    ]
        .filter(event => Boolean(event.time))
        .sort(
            (a, b) =>
                new Date(a.time) - new Date(b.time)
        );


    const fields = [

        ["Order ID", order.id],

        [
            "Restaurant ID",
            order.restaurant_id || "Not available",
        ],

        [
            "Rider",
            order.rider_id || "Not assigned",
        ],

        [
            "Created at",
            formatOrderDate(order.created_at),
        ],

    ];


    const hasPayment = [
        "SUCCEEDED",
        "REFUNDED",
    ].includes(order.payment_status);


    return (
        <dialog
            ref={dialogRef}
            className="order-details-dialog"
            aria-labelledby={titleId}
            onCancel={event => {

                event.preventDefault();

                onClose();

            }}
        >

            <header className="order-modal-header">

                <div className="order-modal-title">

                    <ClipboardList size={23} />

                    <h2 id={titleId}>

                        Order details

                    </h2>

                </div>


                <button
                    type="button"
                    className="order-modal-close"
                    aria-label="Close order details"
                    onClick={onClose}
                    autoFocus
                >

                    <X size={21} />

                </button>

            </header>


            <section className="order-modal-summary">

                <div>

                    <h3>

                        {order.description || "Food order"}

                    </h3>


                    <StatusBadge
                        order={order}
                        arrived={arrived}
                    />

                </div>


                <div className="order-modal-price">

                    <strong>

                        {formatCoins(order.total)} TC

                    </strong>


                    <PaymentBadge order={order} />

                </div>

            </section>


            <OrderTimeline
                order={order}
                arrived={arrived}
            />


            <section className="order-details">

                <h3>Order information</h3>


                <dl className="order-detail-fields">

                    {fields.map(([label, value]) => (

                        <div key={label}>

                            <dt>{label}</dt>

                            <dd>{value}</dd>

                        </div>

                    ))}

                </dl>


                {order.status === "ACCEPTED" &&
                    order.preparation_due_at && (

                    <div className="order-preparation-note">

                        <Clock3 size={18} />

                        <span>

                            Estimated preparation completion:

                            {" "}

                            {formatOrderDate(
                                order.preparation_due_at
                            )}

                        </span>

                    </div>

                )}


                {Number.isFinite(order.delivery_lat) &&
                    Number.isFinite(order.delivery_lng) && (

                    <div className="order-location-note">

                        <MapPin size={19} />

                        <div>

                            <strong>

                                Tracking destination

                            </strong>


                            <span>

                                {order.delivery_lat.toFixed(5)},

                                {" "}

                                {order.delivery_lng.toFixed(5)}

                            </span>

                        </div>

                    </div>

                )}


                {events.length > 0 && (

                    <section className="order-activity">

                        <h4>Order activity</h4>


                        {events.map(event => (

                            <div
                                className="order-activity-item"
                                key={`${event.label}-${event.time}`}
                            >

                                <span className="order-activity-icon">

                                    <Check size={14} />

                                </span>


                                <div>

                                    <strong>

                                        {event.label}

                                    </strong>


                                    <span>

                                        {formatOrderDate(event.time)}

                                    </span>

                                </div>

                            </div>

                        ))}

                    </section>

                )}

            </section>


            <footer className="order-modal-actions">

                {hasPayment && (

                    <button
                        type="button"
                        className="cs-receipt-button"
                        onClick={onReceipt}
                    >

                        <ReceiptText size={17} />

                        View receipt

                    </button>

                )}


                <button
                    type="button"
                    className="order-modal-done"
                    onClick={onClose}
                >

                    Done

                </button>

            </footer>

        </dialog>
    );

}


// =====================================================
// MAIN CUSTOMER ORDER CARD
// =====================================================

export default function OrderCard({
    order,
    confirmation,
    busy,
    onCancel,
    onHide,
    onPay,
    onReceived,
}) {

    const [showDetails, setShowDetails] =
        useState(false);

    const [showReceipt, setShowReceipt] =
        useState(false);


    const remaining = useDeliveryConfirmationCountdown(confirmation);

    const arrived =
        order.status === "PICKED_UP" &&

        order.payment_status === "SUCCEEDED" &&

        confirmation?.arrived === true &&

        confirmation?.verified !== true;


    const hasPayment = [
        "SUCCEEDED",
        "REFUNDED",
    ].includes(order.payment_status);


    function openReceipt() {

        setShowDetails(false);

        setShowReceipt(true);

    }


    return (
        <article
            className={`customer-order-card ${
                arrived
                    ? "order-awaiting-receive"
                    : ""
            }`}
        >

            <header className="order-card-header">

                <div className="order-identity">

                    <div className="order-food-icon">

                        <ShoppingBag
                            size={25}
                            strokeWidth={1.8}
                        />

                    </div>


                    <div className="order-identity-text">

                        <h3>

                            {order.description || "Food order"}

                        </h3>


                        <span className="order-short-id">

                            #{order.id.slice(0, 8).toUpperCase()}

                        </span>


                        <span className="order-created-date">

                            {formatOrderDate(order.created_at)}

                        </span>

                    </div>

                </div>


                <div className="order-price-block">

                    <strong>

                        {formatCoins(order.total)} TC

                    </strong>


                    <PaymentBadge order={order} />

                </div>

            </header>


            <div className="order-card-status">

                <StatusBadge
                    order={order}
                    arrived={arrived}
                />


                <p>

                    {arrived
                        ? "Your rider has arrived. Confirm your delivery with OTP."
                        : getOrderStatusMessage(order)}

                </p>

            </div>


            <OrderTimeline
                order={order}
                arrived={arrived}
            />


            <footer className="order-card-footer">

                <button
                    type="button"
                    className="order-detail-toggle"
                    aria-haspopup="dialog"
                    onClick={() => setShowDetails(true)}
                >

                    View details

                    <ChevronRight size={17} />

                </button>


                <div className="order-card-actions">

                    {hasPayment && (

                        <button
                            type="button"
                            className="cs-receipt-button"
                            onClick={openReceipt}
                        >

                            <ReceiptText size={17} />

                            View receipt

                        </button>

                    )}


                    {arrived ? (

                        <>
                        <div className={`delivery-confirmation-countdown ${remaining !== null && remaining <= 60 ? "urgent" : ""}`}>
                            <strong>{remaining === 0 ? "Confirmation expired" : formatConfirmationTime(remaining)}</strong>
                            <span>No simulated refund if the deadline expires.</span>
                        </div>
                        <OrderReceiveAction
                            disabled={remaining === 0}
                            orderId={order.id}
                            onReceived={result => {

                                onReceived?.(
                                    order.id,
                                    result
                                );

                            }}
                        />
                        </>

                    ) : (

                        !isTerminalOrder(order) &&

                        order.payment_status === "SUCCEEDED" && (

                            <Link
                                className="cs-receipt-button order-track-button"
                                to={`/orders/${order.id}/track`}
                            >

                                <Bike size={17} />

                                Track order

                            </Link>

                        )

                    )}


                    {canPayOrder(order) && (

                        <button
                            type="button"
                            className="order-action pay"
                            disabled={busy}
                            onClick={() => onPay(order)}
                        >

                            <Wallet size={16} />

                            Pay now

                        </button>

                    )}


                    {canCancelOrder(order) && (

                        <button
                            type="button"
                            className="order-action danger"
                            disabled={busy}
                            onClick={() => onCancel(order)}
                        >

                            <XCircle size={16} />

                            Cancel

                        </button>

                    )}


                    {isTerminalOrder(order) && (

                        <button
                            type="button"
                            className="order-action neutral"
                            disabled={busy}
                            onClick={() => onHide(order)}
                        >

                            <Trash2 size={16} />

                            Hide from history

                        </button>

                    )}

                </div>

            </footer>


            {showDetails && (

                <OrderDetailsDialog
                    order={order}
                    arrived={arrived}
                    onClose={() => setShowDetails(false)}
                    onReceipt={openReceipt}
                />

            )}


            {showReceipt && (

                <ReceiptDialog
                    orderId={order.id}
                    onClose={() => setShowReceipt(false)}
                />

            )}

        </article>
    );

}