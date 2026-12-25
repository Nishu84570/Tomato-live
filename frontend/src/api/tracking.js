import api, { readSession } from "./client";

const STREAM_TIMEOUT = 20000;

export const ETA_SOURCE_LABELS = {
    PAYMENT_PENDING:
        "Waiting for payment",

    ESTIMATED_PREPARATION:
        "Your food is being prepared",

    WAITING_FOR_RIDER:
        "Finding an available delivery partner",

    LIVE_PICKUP_ESTIMATE:
        "Estimated arrival including food pickup",

    LIVE_DELIVERY_ESTIMATE:
        "Based on current rider location",

    RIDER_LOCATION_UNAVAILABLE:
        "Waiting for fresh GPS information",

    AWAITING_CONFIRMATION:
        "Your delivery partner has arrived",

    DELIVERED:
        "Delivery completed successfully",

    CANCELLED:
        "Order cancelled",
};

export function isTrackingTerminal(snapshot) {
    return (
        snapshot?.status === "DELIVERED" ||
        snapshot?.status === "CANCELLED"
    );
}

export function isValidLocation(location) {
    return Boolean(
        location &&
        Number.isFinite(location.lat) &&
        Number.isFinite(location.lng) &&
        location.lat >= -90 &&
        location.lat <= 90 &&
        location.lng >= -180 &&
        location.lng <= 180
    );
}

// ==========================================
// TRACKING SNAPSHOT
// ==========================================

export async function getTrackingSnapshot(
    orderId,
    signal
) {
    const response = await api.get(
        `/orders/${encodeURIComponent(orderId)}/tracking`,
        { signal }
    );

    return response.data;
}

// ==========================================
// RIDER AND DELIVERY CONFIRMATION
// ==========================================

export async function getDeliveryConfirmation(
    orderId,
    signal
) {
    const response = await api.get(
        `/orders/${encodeURIComponent(orderId)}/delivery-confirmation`,
        { signal }
    );

    return response.data;
}

export async function verifyDeliveryOtp(
    orderId,
    otp,
    signal
) {
    const response = await api.post(
        `/orders/${encodeURIComponent(orderId)}/delivery-confirmation/verify`,
        {
            otp: String(otp),
        },
        { signal }
    );

    return response.data;
}

export function isPermanentTrackingError(error) {
    const status =
        error?.status ??
        error?.response?.status;

    return [400, 401, 403, 404].includes(status);
}

// ==========================================
// AUTHENTICATED SSE CONNECTION
// ==========================================

export async function streamTracking(
    orderId,
    {
        signal,
        onEvent,
    }
) {
    const session = readSession();

    const token =
        typeof session === "string"

            ? session

            : session?.token ||
              session?.accessToken ||
              session?.access_token ||
              session?.user?.token;

    if (!token) {
        const error = new Error(
            "Please sign in to continue tracking."
        );

        error.status = 401;

        throw error;
    }

    const baseUrl = String(
        api.defaults.baseURL || "/api"
    ).replace(/\/+$/, "");

    const streamUrl =
        `${baseUrl}/orders/${encodeURIComponent(orderId)}/track`;

    const controller =
        new AbortController();

    let watchdog;
    let reader;
    let timedOut = false;

    function relayAbort() {
        controller.abort();
    }

    function resetWatchdog() {
        clearTimeout(watchdog);

        watchdog = setTimeout(() => {
            timedOut = true;
            controller.abort();
        }, STREAM_TIMEOUT);
    }

    if (signal?.aborted) {
        controller.abort();
    } else {
        signal?.addEventListener(
            "abort",
            relayAbort,
            { once: true }
        );
    }

    try {
        resetWatchdog();

        const response = await fetch(
            streamUrl,
            {
                method: "GET",

                headers: {
                    Authorization: `Bearer ${token}`,
                    Accept: "text/event-stream",
                },

                cache: "no-store",

                redirect: "error",

                signal: controller.signal,
            }
        );

        if (!response.ok) {

            const error = new Error(
                `Tracking connection failed (${response.status}).`
            );

            error.status = response.status;

            throw error;
        }

        const contentType =
            response.headers.get("content-type") || "";

        if (
            !contentType.includes("text/event-stream") ||
            !response.body
        ) {
            throw new Error(
                "Invalid tracking stream response."
            );
        }

        reader = response.body.getReader();

        const decoder =
            new TextDecoder("utf-8");

        let buffer = "";
        let eventName = "";
        let eventData = [];
        let dataLength = 0;

        function processLine(rawLine) {

            const line =
                rawLine.replace(/\r$/, "");

            if (line === "") {

                let shouldContinue = true;

                if (
                    eventName === "tracking" &&
                    eventData.length > 0
                ) {

                    let snapshot;

                    try {

                        snapshot = JSON.parse(
                            eventData.join("\n")
                        );

                    } catch {

                        throw new Error(
                            "Invalid tracking event received."
                        );
                    }

                    if (snapshot?.order_id !== orderId) {

                        throw new Error(
                            "Unexpected tracking order received."
                        );
                    }

                    shouldContinue =
                        onEvent(snapshot) !== false;
                }

                eventName = "";
                eventData = [];
                dataLength = 0;

                return shouldContinue;
            }

            // SSE heartbeat.

            if (line.startsWith(":")) {
                return true;
            }

            const separator =
                line.indexOf(":");

            const field =
                separator === -1
                    ? line
                    : line.slice(0, separator);

            let value =
                separator === -1
                    ? ""
                    : line.slice(separator + 1);

            if (value.startsWith(" ")) {
                value = value.slice(1);
            }

            if (field === "event") {

                eventName = value;

            } else if (field === "data") {

                dataLength += value.length;

                if (dataLength > 256000) {

                    throw new Error(
                        "Tracking event exceeds supported size."
                    );
                }

                eventData.push(value);
            }

            return true;
        }

        while (!controller.signal.aborted) {

            const { value, done } =
                await reader.read();

            if (done) {
                return;
            }

            resetWatchdog();

            buffer += decoder.decode(
                value,
                { stream: true }
            );

            if (buffer.length > 512000) {

                throw new Error(
                    "Tracking stream buffer exceeds supported size."
                );
            }

            let newline;

            while (
                (newline = buffer.indexOf("\n")) !== -1
            ) {

                const line =
                    buffer.slice(0, newline);

                buffer =
                    buffer.slice(newline + 1);

                if (!processLine(line)) {
                    return;
                }
            }
        }

    } catch (error) {

        if (timedOut && !signal?.aborted) {

            throw new Error(
                "Tracking connection timed out."
            );
        }

        throw error;

    } finally {

        clearTimeout(watchdog);

        if (reader) {

            try {
                await reader.cancel();
            } catch {
                // Connection may already be closed.
            }

            reader.releaseLock();
        }

        controller.abort();

        signal?.removeEventListener(
            "abort",
            relayAbort
        );
    }
}