import {
    useCallback,
    useEffect,
    useRef,
    useState,
} from "react";

import api, { getApiError } from "./client";

// ==========================================
// RESTAURANT APIs
// ==========================================

export async function getRestaurantPickups(
    page = 0,
    size = 30,
    signal
) {
    const { data } = await api.get(
        "/restaurants/me/pickups",
        {
            params: { page, size },
            signal,
        }
    );

    return data;
}

export async function updateRestaurantPickup(
    orderId,
    status,
    signal
) {
    const { data } = await api.post(
        `/restaurants/me/pickups/${orderId}/status`,
        { status },
        { signal }
    );

    return data;
}

// ==========================================
// RIDER APIs
// ==========================================

export async function getRiderPickupRoute(
    orderId,
    signal
) {
    const { data } = await api.get(
        `/rider-dashboard/me/pickups/${orderId}`,
        { signal }
    );

    return data;
}

export async function collectRiderPickup(
    orderId,
    stopNo,
    signal
) {
    const { data } = await api.post(
        `/rider-dashboard/me/pickups/${orderId}/${stopNo}/collect`,
        null,
        { signal }
    );

    return data;
}

// ==========================================
// REUSABLE POLLING HOOK
// ==========================================

function usePickupResource(loader, interval = 5000) {

    const [data, setData] = useState(null);
    const [loading, setLoading] = useState(true);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [actionError, setActionError] = useState("");
    const [revision, setRevision] = useState(0);

    const actionRef = useRef(null);

    const refresh = useCallback(() => {
        setRevision(value => value + 1);
    }, []);

    useEffect(() => {

        const controller = new AbortController();

        let timer;

        async function load() {

            if (controller.signal.aborted) return;

            setLoading(true);

            try {

                const response = await loader(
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
                        "Unable to load pickup information."
                    );
                }

            } finally {

                if (!controller.signal.aborted) {

                    setLoading(false);

                    timer = setTimeout(
                        load,
                        interval
                    );
                }
            }
        }

        load();

        return () => {
            controller.abort();
            clearTimeout(timer);
        };

    }, [loader, interval, revision]);

    useEffect(() => {

        return () => {
            actionRef.current?.abort();
            actionRef.current = null;
        };

    }, []);

    async function runAction(operation) {

        if (actionRef.current) return false;

        const controller = new AbortController();

        actionRef.current = controller;

        setBusy(true);
        setActionError("");

        try {

            await operation(controller.signal);

            if (controller.signal.aborted) return false;

            refresh();

            return true;

        } catch (exception) {

            if (!controller.signal.aborted) {

                setActionError(
                    getApiError(exception) ||
                    "Unable to complete pickup action."
                );

                refresh();
            }

            return false;

        } finally {

            if (actionRef.current === controller) {
                actionRef.current = null;
                setBusy(false);
            }
        }
    }

    return {
        data,
        loading,
        busy,
        error,
        actionError,
        refresh,
        runAction,
    };
}

// ==========================================
// RESTAURANT PICKUP HOOK
// ==========================================

export function useRestaurantPickups(
    page = 0,
    size = 30
) {

    const loader = useCallback(
        signal => getRestaurantPickups(
            page,
            size,
            signal
        ),
        [page, size]
    );

    return usePickupResource(loader, 5000);
}

// ==========================================
// RIDER PICKUP HOOK
// ==========================================

export function useRiderPickupRoute(orderId) {

    const loader = useCallback(
        signal => getRiderPickupRoute(
            orderId,
            signal
        ),
        [orderId]
    );

    return usePickupResource(loader, 3000);
}