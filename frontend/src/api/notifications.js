import api, { readSession } from "./client";

export const NOTIFICATION_LABELS = {
    ORDER_PLACED: "Order",
    PAYMENT_SUCCEEDED: "Payment",
    RESTAURANT_ACCEPTED: "Restaurant",
    FOOD_READY: "Preparation",
    RIDER_ASSIGNED: "Delivery",
    ORDER_PICKED_UP: "Delivery",
    ORDER_DELIVERED: "Delivered",
    ORDER_CANCELLED: "Cancellation",
    REFUND_COMPLETED: "Refund",
    CASHBACK_CREDITED: "Cashback",
    DAILY_CHECK_IN_REWARD: "Daily reward",
    QUIZ_REWARD: "Quiz reward",
    WEEKLY_CHALLENGE_COMPLETED: "Weekly challenge",
    WEEKLY_REWARD_CREDITED: "Weekly reward",
    DELIVERY_DELAYED: "Delivery delay",
    SYSTEM_ANNOUNCEMENT: "System",
};

const NOTIFICATION_EVENTS = new Set([
    "notification",
    "notification-read",
    "notifications-read-all",
    "notification-deleted",
]);

const HEARTBEAT_TIMEOUT = 45000;

const MAX_EVENT_SIZE = 262144;

export async function getNotifications(
    page = 0,
    size = 15,
    unreadOnly = false,
    signal
) {
    const { data } = await api.get(
        "/notifications",
        {
            params: {
                page,
                size,
                unreadOnly,
            },
            signal,
        }
    );

    return {
        notifications: Array.isArray(
            data.notifications
        )
            ? data.notifications
            : [],

        page: data.page ?? 0,

        size: data.size ?? size,

        totalElements: data.totalElements ?? 0,

        totalPages: data.totalPages ?? 0,

        unreadCount: data.unreadCount ?? 0,

        hasNext: Boolean(data.hasNext),
    };
}

export async function getUnreadCount(signal) {
    const { data } = await api.get(
        "/notifications/unread-count",
        { signal }
    );

    return data.unreadCount;
}

export async function markNotificationAsRead(
    notificationId,
    signal
) {
    const { data } = await api.patch(
        `/notifications/${notificationId}/read`,
        null,
        { signal }
    );

    return data;
}

export async function markAllNotificationsAsRead(
    signal
) {
    const { data } = await api.patch(
        "/notifications/read-all",
        null,
        { signal }
    );

    return data;
}

export async function deleteNotification(
    notificationId,
    signal
) {
    await api.delete(
        `/notifications/${notificationId}`,
        { signal }
    );
}

export function formatNotificationTime(value) {
    if (!value) {
        return "";
    }

    const timestamp =
        new Date(value).getTime();

    if (!Number.isFinite(timestamp)) {
        return "";
    }

    const seconds = Math.floor(
        Math.max(
            0,
            Date.now() - timestamp
        ) / 1000
    );

    if (seconds < 60) {
        return "Just now";
    }

    if (seconds < 3600) {
        return `${Math.floor(
            seconds / 60
        )} min ago`;
    }

    if (seconds < 86400) {
        return `${Math.floor(
            seconds / 3600
        )} hr ago`;
    }

    if (seconds < 604800) {
        const days = Math.floor(
            seconds / 86400
        );

        return `${days} day${
            days === 1 ? "" : "s"
        } ago`;
    }

    return new Date(
        timestamp
    ).toLocaleDateString(
        "en-IN",
        {
            day: "numeric",
            month: "short",
            year: "numeric",
        }
    );
}


/* ==========================================
   ABORTABLE RETRY DELAY
========================================== */

function wait(milliseconds, signal) {
    return new Promise((resolve) => {
        if (signal.aborted) {
            resolve();
            return;
        }

        let timer;

        function finish() {
            clearTimeout(timer);

            signal.removeEventListener(
                "abort",
                finish
            );

            resolve();
        }

        timer = setTimeout(
            finish,
            milliseconds
        );

        signal.addEventListener(
            "abort",
            finish,
            { once: true }
        );
    });
}


/* ==========================================
   SSE PAYLOAD PARSER
========================================== */

function createEventParser(onMessage) {
    let buffer = "";

    let eventName = "message";

    let dataLines = [];

    let dataSize = 0;

    function dispatchEvent() {
        const currentEvent = eventName;

        const currentData =
            dataLines.join("\n");

        eventName = "message";

        dataLines = [];

        dataSize = 0;

        if (
            currentEvent === "message" &&
            !currentData
        ) {
            return;
        }

        let payload = null;

        if (currentData) {
            try {
                payload = JSON.parse(
                    currentData
                );
            } catch {
                payload = null;
            }
        }

        onMessage(
            currentEvent,
            payload
        );
    }

    function processLine(rawLine) {
        const line = rawLine.endsWith("\r")
            ? rawLine.slice(0, -1)
            : rawLine;

        if (line === "") {
            dispatchEvent();
            return;
        }

        if (line.startsWith(":")) {
            return;
        }

        const separator =
            line.indexOf(":");

        const field =
            separator === -1
                ? line
                : line.slice(
                    0,
                    separator
                );

        let value =
            separator === -1
                ? ""
                : line.slice(
                    separator + 1
                );

        if (value.startsWith(" ")) {
            value = value.slice(1);
        }

        if (field === "event") {
            eventName =
                value || "message";
        }

        if (field === "data") {
            dataSize += value.length + 1;

            if (
                dataSize >
                MAX_EVENT_SIZE
            ) {
                throw new Error(
                    "Notification event too large."
                );
            }

            dataLines.push(value);
        }
    }

    return {
        push(chunk) {
            buffer += chunk;

            let newline;

            while (
                (newline =
                    buffer.indexOf("\n")) !== -1
            ) {
                const line = buffer.slice(
                    0,
                    newline
                );

                buffer = buffer.slice(
                    newline + 1
                );

                processLine(line);
            }

            if (
                buffer.length >
                MAX_EVENT_SIZE
            ) {
                throw new Error(
                    "Notification event too large."
                );
            }
        },
    };
}


/* ==========================================
   AUTHENTICATED LIVE NOTIFICATION STREAM
========================================== */

export async function connectNotificationStream({
    signal,
    onEvent,
    onPayload,
    onStatus,
}) {
    let attempts = 0;

    while (!signal.aborted) {
        const session = readSession();

        const token =
            session?.token ||
            session?.accessToken;

        if (!token) {
            onStatus?.("offline");
            return;
        }

        const connection =
            new AbortController();

        function cancelConnection() {
            connection.abort();
        }

        signal.addEventListener(
            "abort",
            cancelConnection,
            { once: true }
        );

        let heartbeatTimer;

        let reader;

        let retryAfter = 0;

        function resetHeartbeat() {
            clearTimeout(
                heartbeatTimer
            );

            heartbeatTimer = setTimeout(
                () => {
                    connection.abort();
                },
                HEARTBEAT_TIMEOUT
            );
        }

        try {
            onStatus?.(
                attempts === 0
                    ? "connecting"
                    : "reconnecting"
            );

            const baseUrl = (
                api.defaults.baseURL ||
                "/api"
            ).replace(/\/+$/, "");

            resetHeartbeat();

            const response = await fetch(
                `${baseUrl}/notifications/stream`,
                {
                    method: "GET",

                    headers: {
                        Authorization:
                            `Bearer ${token}`,

                        Accept:
                            "text/event-stream",
                    },

                    cache: "no-store",

                    signal:
                        connection.signal,
                }
            );

            if (
                response.status === 401 ||
                response.status === 403
            ) {
                onStatus?.("offline");
                return;
            }

            if (
                response.status === 429
            ) {
                const seconds = Number(
                    response.headers.get(
                        "Retry-After"
                    )
                );

                retryAfter =
                    Number.isFinite(seconds) &&
                    seconds > 0
                        ? seconds * 1000
                        : 60000;
            }

            if (
                !response.ok ||
                !response.body ||
                !response.headers
                    .get("Content-Type")
                    ?.includes(
                        "text/event-stream"
                    )
            ) {
                throw new Error(
                    "Notification stream unavailable."
                );
            }

            reader =
                response.body.getReader();

            const decoder =
                new TextDecoder();

            const parser =
                createEventParser(
                    (eventName, payload) => {
                        if (
                            signal.aborted
                        ) {
                            return;
                        }

                        if (
                            eventName ===
                            "connected"
                        ) {
                            attempts = 0;

                            onStatus?.(
                                "connected"
                            );

                            onPayload?.(
                                eventName,
                                payload
                            );

                            onEvent?.(
                                eventName
                            );

                            return;
                        }

                        if (
                            NOTIFICATION_EVENTS.has(
                                eventName
                            )
                        ) {
                            onPayload?.(
                                eventName,
                                payload
                            );

                            // Preserve the original
                            // callback contract.
                            onEvent?.(
                                eventName
                            );
                        }
                    }
                );

            while (
                !signal.aborted
            ) {
                const {
                    value,
                    done,
                } = await reader.read();

                if (done) {
                    break;
                }

                resetHeartbeat();

                parser.push(
                    decoder.decode(
                        value,
                        {
                            stream: true,
                        }
                    )
                );
            }
        } catch {
            if (signal.aborted) {
                return;
            }
        } finally {
            clearTimeout(
                heartbeatTimer
            );

            connection.abort();

            signal.removeEventListener(
                "abort",
                cancelConnection
            );

            if (reader) {
                try {
                    await reader.cancel();
                } catch {
                    // Stream already closed.
                }

                reader.releaseLock();
            }
        }

        if (signal.aborted) {
            return;
        }

        onStatus?.("reconnecting");

        const delay = Math.max(
            retryAfter,
            Math.min(
                30000,
                1000 *
                    2 ** Math.min(
                        attempts,
                        5
                    )
            )
        );

        attempts += 1;

        await wait(
            delay,
            signal
        );
    }
}