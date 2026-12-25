import { useState } from "react";

import {
    Bell,
    Package,
    CreditCard,
    ChefHat,
    Bike,
    CircleCheck,
    CircleX,
    Gift,
    Wallet,
    Clock3,
    Sparkles,
    Trophy,
    Check,
    Trash2,
    ArrowUpRight,
} from "lucide-react";

import { Link } from "react-router-dom";

import {
    NOTIFICATION_LABELS,
    formatNotificationTime,
} from "../api/notifications";

import "../styles/components/NotificationCard.css";

const NOTIFICATION_CONFIG = {
    ORDER_PLACED: {
        icon: Package,
        color: "orange",
    },

    PAYMENT_SUCCEEDED: {
        icon: CreditCard,
        color: "green",
    },

    RESTAURANT_ACCEPTED: {
        icon: ChefHat,
        color: "orange",
    },

    FOOD_READY: {
        icon: ChefHat,
        color: "orange",
    },

    RIDER_ASSIGNED: {
        icon: Bike,
        color: "blue",
    },

    ORDER_PICKED_UP: {
        icon: Bike,
        color: "blue",
    },

    ORDER_DELIVERED: {
        icon: CircleCheck,
        color: "green",
    },

    ORDER_CANCELLED: {
        icon: CircleX,
        color: "red",
    },

    REFUND_COMPLETED: {
        icon: Wallet,
        color: "green",
    },

    CASHBACK_CREDITED: {
        icon: Gift,
        color: "purple",
    },

    DAILY_CHECK_IN_REWARD: {
        icon: Gift,
        color: "purple",
    },

    QUIZ_REWARD: {
        icon: Sparkles,
        color: "purple",
    },

    WEEKLY_CHALLENGE_COMPLETED: {
        icon: Trophy,
        color: "gold",
    },

    WEEKLY_REWARD_CREDITED: {
        icon: Trophy,
        color: "gold",
    },

    DELIVERY_DELAYED: {
        icon: Clock3,
        color: "red",
    },

    SYSTEM_ANNOUNCEMENT: {
        icon: Bell,
        color: "neutral",
    },
};

export default function NotificationCard({
    notification,
    onRead,
    onDelete,
    onNavigate,
    disabled = false,
}) {
    const [
        confirmDelete,
        setConfirmDelete,
    ] = useState(false);

    const config =
        NOTIFICATION_CONFIG[
            notification.type
        ] || {
            icon: Bell,
            color: "neutral",
        };

    const Icon = config.icon;

    function handleRead() {
        if (
            notification.read ||
            disabled
        ) {
            return;
        }

        onRead(notification.id);
    }

    function handleCardClick(event) {
        if (
            event.target.closest?.(
                "button, a"
            )
        ) {
            return;
        }

        handleRead();
    }

    async function handleDelete() {
        const deleted =
            await onDelete(
                notification.id
            );

        if (!deleted) {
            setConfirmDelete(false);
        }
    }

    function handleOrderNavigation() {
        if (
            !notification.read &&
            !disabled
        ) {
            onRead(notification.id);
        }

        onNavigate?.();
    }

    return (
        <article
            className={`notification-card ${
                notification.read
                    ? "notification-card-read"
                    : "notification-card-unread"
            }`}
            onClick={handleCardClick}
        >
            <div
                className={`notification-card-icon notification-color-${config.color}`}
                aria-hidden="true"
            >
                <Icon
                    size={21}
                    strokeWidth={1.8}
                />
            </div>

            <div className="notification-card-body">
                <div className="notification-card-category">
                    <span>
                        {NOTIFICATION_LABELS[
                            notification.type
                        ] || "Notification"}
                    </span>

                    {!notification.read && (
                        <span
                            className="notification-unread-dot"
                            aria-label="Unread"
                        />
                    )}
                </div>

                <h3>
                    {notification.title}
                </h3>

                <p>
                    {notification.message}
                </p>

                <time
                    dateTime={
                        notification.createdAt
                    }
                >
                    {formatNotificationTime(
                        notification.createdAt
                    )}
                </time>

                {notification.orderId && (
                    <Link
                        to={`/orders/${notification.orderId}/track`}
                        className="notification-order-link"
                        onClick={
                            handleOrderNavigation
                        }
                    >
                        View order

                        <ArrowUpRight size={14} />
                    </Link>
                )}

                {confirmDelete && (
                    <div className="notification-delete-confirm">
                        <p>
                            Permanently delete this notification?
                        </p>

                        <div>
                            <button
                                type="button"
                                className="notification-confirm-cancel"
                                disabled={disabled}
                                onClick={() =>
                                    setConfirmDelete(false)
                                }
                            >
                                Cancel
                            </button>

                            <button
                                type="button"
                                className="notification-confirm-delete"
                                disabled={disabled}
                                onClick={handleDelete}
                            >
                                Delete
                            </button>
                        </div>
                    </div>
                )}
            </div>

            <div className="notification-card-actions">
                {!notification.read && (
                    <button
                        type="button"
                        title="Mark as read"
                        aria-label="Mark notification as read"
                        disabled={disabled}
                        onClick={handleRead}
                    >
                        <Check size={17} />
                    </button>
                )}

                <button
                    type="button"
                    title="Delete notification"
                    aria-label="Delete notification"
                    disabled={disabled}
                    onClick={() =>
                        setConfirmDelete(
                            (previous) =>
                                !previous
                        )
                    }
                >
                    <Trash2 size={16} />
                </button>
            </div>
        </article>
    );
}