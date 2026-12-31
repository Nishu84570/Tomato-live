import api from "./client";

export async function getOperationsOverview(signal, period) {
    const { data } = await api.get(
        "/ops/overview",
        { signal, ...(period ? { params: { period } } : {}) }
    );

    return data;
}

export async function getDispatchMetrics(signal, period) {
    const { data } = await api.get(
        "/ops/dispatch",
        { signal, ...(period ? { params: { period } } : {}) }
    );

    return data;
}

export async function getDelayAnalytics(
    limit = 30,
    signal,
    period
) {
    const { data } = await api.get(
        "/ops/delays",
        {
            params: {
                ...(period ? { period } : {}),
                limit: Math.max(
                    1,
                    Math.min(100, limit)
                ),
            },
            signal,
        }
    );

    return data;
}

export async function getOrderDelay(
    orderId,
    signal
) {
    const { data } = await api.get(
        `/ops/orders/${encodeURIComponent(orderId)}/delay`,
        { signal }
    );

    return data;
}

export async function getOperationsDashboard(signal, period) {
    const [overview, dispatch, delays] =
        await Promise.all([
            getOperationsOverview(signal, period),

            getDispatchMetrics(signal, period),

            getDelayAnalytics(30, signal, period),
        ]);

    return {
        overview,
        dispatch,
        delays,
        fetchedAt: new Date().toISOString(),
    };
}

export function formatNumber(value) {
    if (
        value === null ||
        value === undefined ||
        value === "" ||
        !Number.isFinite(Number(value))
    ) {
        return "—";
    }

    return new Intl.NumberFormat("en-IN", {
        maximumFractionDigits: 2,
    }).format(Number(value));
}

export function formatPercentage(value) {
    if (
        value === null ||
        value === undefined ||
        !Number.isFinite(Number(value))
    ) {
        return "Unavailable";
    }

    return `${Number(value).toFixed(1)}%`;
}

export function formatDuration(seconds) {
    if (
        seconds === null ||
        seconds === undefined ||
        !Number.isFinite(Number(seconds))
    ) {
        return "Unavailable";
    }

    const total = Math.max(
        0,
        Math.floor(Number(seconds))
    );

    if (total < 60) {
        return `${total}s`;
    }

    if (total < 3600) {
        return `${Math.floor(total / 60)}m ${total % 60}s`;
    }

    return `${Math.floor(total / 3600)}h ${Math.floor(
        (total % 3600) / 60
    )}m`;
}

export function formatOperationsLabel(value) {
    if (!value) {
        return "Unavailable";
    }

    return String(value)
        .replaceAll("_", " ")
        .toLowerCase()
        .replace(/\b\w/g, (letter) =>
            letter.toUpperCase()
        );
}

export function formatOperationsTime(value) {
    if (!value) {
        return "Unavailable";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "Unavailable";
    }

    return new Intl.DateTimeFormat("en-IN", {
        hour: "numeric",
        minute: "2-digit",
        second: "2-digit",
        hour12: true,
    }).format(date);
}

export function getOrderStatusData(overview) {
    if (!overview) {
        return [];
    }

    return [
        {
            name: "Placed",
            value: overview.placedOrders,
            color: "#9b8bb9",
        },
        {
            name: "Accepted",
            value: overview.acceptedOrders,
            color: "#d49a65",
        },
        {
            name: "Ready",
            value: overview.readyOrders,
            color: "#ddb64f",
        },
        {
            name: "Picked up",
            value: overview.pickedUpOrders,
            color: "#6293bd",
        },
        {
            name: "Delivered",
            value: overview.deliveredOrders,
            color: "#5b9b76",
        },
        {
            name: "Cancelled",
            value: overview.cancelledOrders,
            color: "#d47b72",
        },
    ].map((item) => ({
        ...item,
        value: Number(item.value ?? 0),
    }));
}