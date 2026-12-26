import { useEffect, useMemo, useState } from "react";

export function useDeliveryConfirmationCountdown(confirmation) {
    const expiresAt = confirmation?.expiresAt;
    const serverNow = confirmation?.serverNow;
    const expired = confirmation?.deadlinePassed === true ||
        Boolean(confirmation?.expiredAt) ||
        confirmation?.status === "CANCELLED";
    const verified = confirmation?.verified === true;
    const deadline = useMemo(() => {
        const end = Date.parse(expiresAt);
        const server = Date.parse(serverNow);
        if (!Number.isFinite(end)) return null;
        return performance.now() + end -
            (Number.isFinite(server) ? server : Date.now());
    }, [expiresAt, serverNow]);
    const [now, setNow] = useState(() => performance.now());

    useEffect(() => {
        if (deadline === null || expired || verified) return;
        setNow(performance.now());
        const timer = setInterval(() => setNow(performance.now()), 250);
        return () => clearInterval(timer);
    }, [deadline, expired, verified]);

    if (verified) return null;
    if (expired) return 0;
    if (deadline === null) return null;
    return Math.max(0, Math.ceil((deadline - Math.max(now, performance.now())) / 1000));
}

export function formatConfirmationTime(seconds) {
    if (seconds === null) return "Loading deadline…";
    return String(Math.floor(seconds / 60)).padStart(2, "0") + ":" +
        String(seconds % 60).padStart(2, "0");
}
