import { Link } from "react-router-dom";

import {
    ArrowRight,
    Bike,
    CheckCircle2,
    ChefHat,
    PackageCheck,
    ReceiptText,
    XCircle,
} from "lucide-react";

import {
    ORDER_LABELS,
    formatOrderDate,
} from "../api/orders";

import {
    formatCoins,
} from "../api/checkout";


// =====================================================
// ORDER STATUS BADGES
// =====================================================

function getOrderBadge(status, arrived = false) {

    if (status === "DELIVERED") {

        return {
            label: "Delivered",
            color: "#22c55e",
            background: "#22c55e18",
            border: "#22c55e35",
            Icon: CheckCircle2,
        };
    }

    if (arrived && status === "PICKED_UP") {

        return {
            label: "Receive order",
            color: "#fb7185",
            background: "#be123c20",
            border: "#be123c50",
            Icon: PackageCheck,
        };
    }

    if (status === "PICKED_UP") {

        return {
            label: "On the way",
            color: "#60a5fa",
            background: "#3b82f618",
            border: "#3b82f635",
            Icon: Bike,
        };
    }

    if (status === "READY") {

        return {
            label: "Awaiting pickup",
            color: "#a78bfa",
            background: "#8b5cf618",
            border: "#8b5cf635",
            Icon: PackageCheck,
        };
    }

    if (status === "ACCEPTED") {

        return {
            label: "Preparing",
            color: "#f59e0b",
            background: "#f59e0b18",
            border: "#f59e0b35",
            Icon: ChefHat,
        };
    }

    if (status === "CANCELLED") {

        return {
            label: "Cancelled",
            color: "#ef4444",
            background: "#ef444418",
            border: "#ef444435",
            Icon: XCircle,
        };
    }

    return {
        label: ORDER_LABELS[status] || "Order placed",
        color: "#94a3b8",
        background: "#94a3b818",
        border: "#94a3b835",
        Icon: ReceiptText,
    };
}


// =====================================================
// PREMIUM ORDER CARD
// =====================================================

export default function TrackingOrderCard({
    order,
    confirmation,
}) {

    const delivered =
        order.status === "DELIVERED" ||
        (
            confirmation?.verified === true &&
            confirmation?.status === "DELIVERED"
        );

    const status =
        delivered
            ? "DELIVERED"
            : order.status;

    const arrived =
        status === "PICKED_UP" &&
        Boolean(
            confirmation?.arrived ||
            confirmation?.arrivedAt ||
            order.arrived_at ||
            order.eta_source === "AWAITING_CONFIRMATION"
        );

    const badge =
        getOrderBadge(status, arrived);

    const Icon = badge.Icon;

    return (

        <Link

            to={`/orders/${order.id}/track`}

            className="tracking-order-option"

            style={{
                minHeight: "104px",
                display: "flex",
                alignItems: "center",
                gap: "15px",
                padding: "15px 19px",
                borderRadius: "19px",
                borderLeft: `3px solid ${badge.color}`,
                textDecoration: "none",
            }}

        >

            <div

                className="tracking-order-icon"

                style={{
                    background: badge.background,
                    color: badge.color,
                    width: "49px",
                    height: "49px",
                    borderRadius: "15px",
                    display: "grid",
                    placeItems: "center",
                    flexShrink: 0,
                }}

            >

                <Icon size={24} />

            </div>


            <div

                className="tracking-order-text"

                style={{
                    flex: 1,
                    minWidth: 0,
                    display: "flex",
                    flexDirection: "column",
                    gap: "8px",
                }}

            >

                <strong

                    style={{
                        fontSize: "15px",
                        fontWeight: 750,
                    }}

                >

                    {order.description || "Food order"}

                </strong>


                <span>

                    #{order.id.slice(0, 8).toUpperCase()}

                    {" · "}

                    {formatOrderDate(order.created_at)}

                </span>


                <div

                    style={{
                        display: "flex",
                        alignItems: "center",
                        flexWrap: "wrap",
                        gap: "8px",
                    }}

                >

                    <small

                        style={{
                            fontWeight: 750,
                            color: "var(--theme-text)",
                        }}

                    >

                        {formatCoins(order.total)} TC

                    </small>


                    <span

                        style={{
                            display: "inline-flex",
                            alignItems: "center",
                            gap: "5px",
                            color: badge.color,
                            background: badge.background,
                            border: `1px solid ${badge.border}`,
                            borderRadius: "20px",
                            padding: "5px 10px",
                            fontSize: "10.5px",
                            fontWeight: 750,
                        }}

                    >

                        <Icon size={12} />

                        {badge.label}

                    </span>

                </div>

            </div>


            <ArrowRight

                size={19}

                style={{
                    flexShrink: 0,
                    color: badge.color,
                }}

            />

        </Link>

    );
}