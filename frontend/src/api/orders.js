import api from "./client";

export const ORDER_STEPS = [
    "PLACED",
    "ACCEPTED",
    "READY",
    "PICKED_UP",
    "DELIVERED"
];

export const ORDER_LABELS = {
    PLACED: "Order placed",
    ACCEPTED: "Preparing food",
    READY: "Food ready",
    PICKED_UP: "On the way",
    DELIVERED: "Delivered",
    CANCELLED: "Cancelled"
};

export const PAYMENT_LABELS = {
    PENDING: "Payment pending",
    SUCCEEDED: "Paid",
    REFUNDED: "Refunded"
};

export function isTerminalOrder(order) {

    return [
        "DELIVERED",
        "CANCELLED"
    ].includes(order.status);
}

export function canCancelOrder(order) {

    return [
        "PLACED",
        "ACCEPTED"
    ].includes(order.status);
}

export function canPayOrder(order) {

    return (
        order.status === "PLACED" &&
        order.payment_status === "PENDING"
    );
}

export async function getOrderHistory(
    page = 0,
    size = 12,
    signal
) {

    const response = await api.get(
        "/orders/history",
        {
            params: {
                page,
                size
            },
            signal
        }
    );

    const data = response.data;

    if (!Array.isArray(data?.content)) {
        throw new Error(
            "Invalid order history response."
        );
    }

    const metadata = data.page || data;

    return {

        orders: data.content,

        page: Number(metadata.number ?? page),

        size: Number(metadata.size ?? size),

        totalPages: Number(metadata.totalPages ?? 0),

        totalElements: Number(
            metadata.totalElements ?? data.content.length
        )
    };
}

export async function getOrderDetails(
    orderId,
    signal
) {

    const response = await api.get(
        `/orders/${orderId}`,
        { signal }
    );

    return response.data;
}

export async function cancelOrder(orderId) {

    const response = await api.post(
        `/orders/${orderId}/status`,

        {
            status: "CANCELLED"
        }
    );

    return response.data;
}

export async function hideOrder(orderId) {

    await api.delete(
        `/orders/${orderId}/history`
    );
}

export function formatOrderDate(value) {

    if (!value) {
        return "Not available";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "Not available";
    }

    return new Intl.DateTimeFormat(
        "en-IN",
        {
            day: "numeric",
            month: "short",
            year: "numeric",
            hour: "numeric",
            minute: "2-digit"
        }
    ).format(date);
}

export function getOrderStatusMessage(order) {

    switch (order.status) {

        case "PLACED":

            return order.payment_status === "PENDING"

                ? "Complete your virtual wallet payment."

                : "Waiting for restaurant acceptance.";

        case "ACCEPTED":

            return "The restaurant is preparing your food.";

        case "READY":

            return order.rider_id

                ? "A rider has been assigned to collect your food."

                : "Your food is ready. Finding an available rider.";

        case "PICKED_UP":

            return "Your rider has collected the order.";

        case "DELIVERED":

            return "Your order has been delivered.";

        case "CANCELLED":

            return order.payment_status === "REFUNDED"

                ? "Order cancelled and payment refunded."

                : "This order has been cancelled.";

        default:

            return "Check the latest order details.";
    }
}