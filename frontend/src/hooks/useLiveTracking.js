import {
    useCallback,
    useEffect,
    useState,
} from "react";

import {
    getTrackingSnapshot,
    streamTracking,
    isTrackingTerminal,
    isPermanentTrackingError,
} from "../api/tracking";

import {
    advanceRiderSample,
    parseTrackingTime,
    getLiveMetrics,
} from "../utils/trackingMetrics";

const MAX_RETRY_DELAY = 15000;

const INITIAL_STATE = {
    snapshot: null,
    receivedAt: null,
    riderSample: null,
};

export default function useLiveTracking(
    orderId
) {
    const [tracking, setTracking] =
        useState(INITIAL_STATE);

    const [connection, setConnection] =
        useState("connecting");

    const [error, setError] =
        useState("");

    const [version, setVersion] =
        useState(0);

    const [currentTime, setCurrentTime] =
        useState(
            () => performance.now()
        );


    /* ======================================
       LIVE CONNECTION
    ====================================== */

    useEffect(() => {
        if (!orderId) {
            return;
        }

        const controller =
            new AbortController();

        let retryTimer;

        let disposed = false;

        let failures = 0;

        let terminal = false;

        let newestEventTime =
            -Infinity;

        function applySnapshot(next) {
            if (
                disposed ||
                next?.order_id !== orderId
            ) {
                return false;
            }

            const eventTime =
                parseTrackingTime(
                    next.event_time
                );

            if (
                eventTime !== null &&
                eventTime < newestEventTime
            ) {
                return true;
            }

            if (
                eventTime !== null
            ) {
                newestEventTime =
                    eventTime;
            }

            const receivedAt =
                performance.now();

            setTracking(
                (previous) => ({
                    snapshot: next,

                    receivedAt,

                    riderSample:
                        advanceRiderSample(
                            previous.snapshot
                                ?.order_id === orderId

                                ? previous.riderSample

                                : null,

                            next
                        ),
                })
            );

            setCurrentTime(
                receivedAt
            );

            terminal =
                isTrackingTerminal(
                    next
                );

            return !terminal;
        }

        function scheduleRetry() {
            if (
                disposed ||
                controller.signal.aborted ||
                terminal
            ) {
                return;
            }

            failures += 1;

            const delay = Math.min(
                2000 *
                    2 ** Math.min(
                        failures - 1,
                        3
                    ),

                MAX_RETRY_DELAY
            );

            setConnection(
                "reconnecting"
            );

            retryTimer = setTimeout(
                connect,
                delay
            );
        }

        async function connect() {
            if (
                disposed ||
                terminal
            ) {
                return;
            }

            setConnection(
                failures > 0
                    ? "reconnecting"
                    : "connecting"
            );

            try {
                const initial =
                    await getTrackingSnapshot(
                        orderId,
                        controller.signal
                    );

                if (disposed) {
                    return;
                }

                if (
                    initial?.order_id !== orderId
                ) {
                    throw new Error(
                        "Unexpected tracking order."
                    );
                }

                applySnapshot(initial);

                setError("");

                if (terminal) {
                    setConnection(
                        "finished"
                    );

                    return;
                }

                await streamTracking(
                    orderId,
                    {
                        signal:
                            controller.signal,

                        onEvent: (next) => {
                            if (
                                disposed
                            ) {
                                return false;
                            }

                            failures = 0;

                            const shouldContinue =
                                applySnapshot(
                                    next
                                );

                            setError("");

                            setConnection(
                                terminal

                                    ? "finished"

                                    : "live"
                            );

                            return shouldContinue;
                        },
                    }
                );

                if (
                    disposed ||
                    terminal
                ) {
                    return;
                }

                setError(
                    "Tracking disconnected. Reconnecting..."
                );

                scheduleRetry();

            } catch (exception) {
                if (
                    disposed ||
                    controller.signal.aborted
                ) {
                    return;
                }

                if (
                    isPermanentTrackingError(
                        exception
                    )
                ) {
                    setTracking(
                        INITIAL_STATE
                    );

                    setConnection(
                        "error"
                    );

                    const status =
                        exception.status ??
                        exception.response
                            ?.status;

                    if (
                        status === 401
                    ) {
                        setError(
                            "Your session has expired. Please sign in again."
                        );

                    } else if (
                        status === 403 ||
                        status === 404
                    ) {
                        setError(
                            "This order is unavailable or you cannot access it."
                        );

                    } else {
                        setError(
                            "Invalid tracking request."
                        );
                    }

                    return;
                }

                setError(
                    "Live connection unavailable. Retrying automatically."
                );

                scheduleRetry();
            }
        }

        connect();

        return () => {
            disposed = true;

            clearTimeout(
                retryTimer
            );

            controller.abort();
        };
    }, [
        orderId,
        version,
    ]);


    /* ======================================
       ONE-SECOND DISPLAY CLOCK
    ====================================== */

    const hasSnapshot =
        Boolean(
            tracking.snapshot
        );

    const terminal =
        isTrackingTerminal(
            tracking.snapshot
        );

    useEffect(() => {
        if (
            !hasSnapshot ||
            terminal
        ) {
            return;
        }

        const timer =
            setInterval(() => {
                setCurrentTime(
                    performance.now()
                );
            }, 1000);

        return () =>
            clearInterval(timer);

    }, [
        hasSnapshot,
        terminal,
    ]);


    /* ======================================
       MANUAL RECONNECT
    ====================================== */

    const reconnect =
        useCallback(() => {
            setConnection(
                "connecting"
            );

            setError("");

            setVersion(
                (previous) =>
                    previous + 1
            );
        }, []);

    const metrics =
        getLiveMetrics(
            tracking,
            currentTime,
            connection
        );

    return {
        snapshot:
            tracking.snapshot,

        riderSample:
            tracking.riderSample,

        connection,

        error,

        metrics,

        reconnect,
    };
}