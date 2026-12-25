import {
    useEffect,
    useRef,
    useState,
} from "react";

import api, { getApiError } from "./client";

export async function getRestaurantWorkspace(
    page,
    signal
) {
    const { data } = await api.get(
        "/restaurants/me/workspace",
        {
            params: {
                page,
                size: 30,
            },
            signal,
        }
    );

    return data;
}

export async function getRiderWorkspace(signal) {
    const { data } = await api.get(
        "/rider-dashboard/me",
        { signal }
    );

    return data;
}

export async function updateActorOrderStatus(
    orderId,
    status,
    signal
) {
    const { data } = await api.post(
        `/orders/${orderId}/status`,
        { status },
        { signal }
    );

    return data;
}

export async function acceptRiderOffer(
    riderId,
    offerId,
    signal
) {
    const { data } = await api.post(
        `/riders/${riderId}/offers/${offerId}/accept`,
        null,
        { signal }
    );

    return data;
}

export async function rejectRiderOffer(
    riderId,
    offerId,
    signal
) {
    await api.post(
        `/riders/${riderId}/offers/${offerId}/reject`,
        null,
        { signal }
    );
}

export async function sendRiderLocation(
    riderId,
    lat,
    lng,
    signal
) {
    const { data } = await api.post(
        `/riders/${riderId}/location`,
        {
            lat,
            lng,
        },
        {
            signal,
            timeout: 5000,
        }
    );

    return data;
}

export function formatActorStatus(value) {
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

export function formatCountdown(seconds) {
    const safe = Math.max(
        0,
        Math.ceil(seconds)
    );

    const minutes = Math.floor(safe / 60);

    const remainingSeconds = safe % 60;

    return `${String(minutes).padStart(2, "0")}:${String(
        remainingSeconds
    ).padStart(2, "0")}`;
}

export function remainingSeconds(
    expiresAt,
    now = Date.now()
) {
    if (!expiresAt) {
        return null;
    }

    const expires = new Date(expiresAt).getTime();

    if (!Number.isFinite(expires)) {
        return null;
    }

    return Math.max(
        0,
        Math.ceil((expires - now) / 1000)
    );
}

export function useActorClock(observedAt) {
    const [now, setNow] = useState(Date.now());

    const [offset, setOffset] = useState(0);

    useEffect(() => {
        if (observedAt) {
            const serverTime =
                new Date(observedAt).getTime();

            if (Number.isFinite(serverTime)) {
                setOffset(serverTime - Date.now());
            }
        }
    }, [observedAt]);

    useEffect(() => {
        const timer = setInterval(
            () => setNow(Date.now()),
            1000
        );

        return () => clearInterval(timer);
    }, []);

    return now + offset;
}

export function useActorWorkspace(
    role,
    page = 0
) {
    const [data, setData] = useState(null);

    const [loading, setLoading] = useState(true);

    const [error, setError] = useState("");

    const [actionError, setActionError] =
        useState("");

    const [busy, setBusy] = useState(false);

    const [revision, setRevision] = useState(0);

    const actionRef = useRef(null);

    useEffect(() => {
        const controller = new AbortController();

        let timer;

        async function load() {
            if (controller.signal.aborted) {
                return;
            }

            setLoading(true);

            try {
                const response =
                    role === "RIDER"
                        ? await getRiderWorkspace(
                              controller.signal
                          )
                        : await getRestaurantWorkspace(
                              page,
                              controller.signal
                          );

                if (!controller.signal.aborted) {
                    setData(response);
                    setError("");
                }
            } catch (exception) {
                if (!controller.signal.aborted) {
                    setError(
                        getApiError(exception) ||
                            "Unable to refresh workspace."
                    );
                }
            } finally {
                if (!controller.signal.aborted) {
                    setLoading(false);

                    timer = setTimeout(
                        load,
                        role === "RIDER" ? 3000 : 5000
                    );
                }
            }
        }

        load();

        return () => {
            controller.abort();
            clearTimeout(timer);
        };
    }, [role, page, revision]);

    useEffect(() => {
        return () => {
            actionRef.current?.abort();
            actionRef.current = null;
        };
    }, []);

    function refresh() {
        setRevision(
            (previous) => previous + 1
        );
    }

    async function runAction(operation) {
        if (actionRef.current) {
            return false;
        }

        const controller = new AbortController();

        actionRef.current = controller;

        setBusy(true);
        setActionError("");

        try {
            await operation(controller.signal);

            if (controller.signal.aborted) {
                return false;
            }

            refresh();

            return true;
        } catch (exception) {
            if (!controller.signal.aborted) {
                setActionError(
                    getApiError(exception) ||
                        "Unable to complete action."
                );

                refresh();
            }

            return false;
        } finally {
            if (
                actionRef.current === controller
            ) {
                actionRef.current = null;
                setBusy(false);
            }
        }
    }

    return {
        data,
        loading,
        error,
        actionError,
        busy,
        refresh,
        runAction,
        clearActionError: () => setActionError(""),
    };
}