const EARTH_RADIUS_KM = 6371.0088;

export const RIDER_OFFLINE_TIMEOUT = 60000;

export const TRACKING_STALE_TIMEOUT = 20000;

const SPEED_STALE_TIMEOUT = 20000;

const SPEED_SAMPLE_WINDOW = 3000;

function toRadians(value) {
    return value * Math.PI / 180;
}

export function parseTrackingTime(value) {

    if (value == null) {
        return null;
    }

    if (
        typeof value === "number" &&
        Number.isFinite(value)
    ) {

        return Math.abs(value) < 100000000000

            ? value * 1000

            : value;
    }

    const timestamp =
        Date.parse(value);

    return Number.isFinite(timestamp)

        ? timestamp

        : null;
}

export function isValidPoint(point) {

    return Boolean(
        point &&
        Number.isFinite(point.lat) &&
        Number.isFinite(point.lng) &&
        point.lat >= -90 &&
        point.lat <= 90 &&
        point.lng >= -180 &&
        point.lng <= 180
    );
}

// ==========================================
// HAVERSINE DISTANCE
// ==========================================

export function haversineDistanceKm(
    first,
    second
) {

    if (
        !isValidPoint(first) ||
        !isValidPoint(second)
    ) {
        return null;
    }

    const lat1 =
        toRadians(first.lat);

    const lat2 =
        toRadians(second.lat);

    const latitudeDifference =
        toRadians(second.lat - first.lat);

    const longitudeDifference =
        toRadians(second.lng - first.lng);

    const a =
        Math.sin(latitudeDifference / 2) ** 2 +

        Math.cos(lat1) *
        Math.cos(lat2) *
        Math.sin(longitudeDifference / 2) ** 2;

    return (
        2 *
        EARTH_RADIUS_KM *
        Math.asin(
            Math.sqrt(
                Math.min(1, Math.max(0, a))
            )
        )
    );
}

// ==========================================
// GPS SPEED CALCULATION
// ==========================================

export function calculateRiderSpeed(
    previous,
    current
) {

    if (
        !isValidPoint(previous) ||
        !isValidPoint(current)
    ) {
        return null;
    }

    const previousTime =
        parseTrackingTime(previous.last_seen);

    const currentTime =
        parseTrackingTime(current.last_seen);

    if (
        previousTime === null ||
        currentTime === null
    ) {
        return null;
    }

    const elapsedSeconds =
        (currentTime - previousTime) / 1000;

    if (
        elapsedSeconds < 0.1 ||
        elapsedSeconds > 60
    ) {
        return null;
    }

    const distanceKm =
        haversineDistanceKm(
            previous,
            current
        );

    if (distanceKm === null) {
        return null;
    }

    if (distanceKm < 0.002) {
        return 0;
    }

    const speedKmh =
        distanceKm /
        (elapsedSeconds / 3600);

    if (
        !Number.isFinite(speedKmh) ||
        speedKmh < 0
    ) {
        return null;
    }

    return Math.round(speedKmh * 10) / 10;
}

// ==========================================
// STABLE GPS SAMPLE WINDOW
// ==========================================

export function advanceRiderSample(
    previous,
    snapshot
) {

    const location =
        snapshot?.rider_location;

    const riderId =
        snapshot?.rider_id;

    if (
        !riderId ||
        !isValidPoint(location) ||
        !location.online ||
        snapshot.status === "DELIVERED" ||
        snapshot.status === "CANCELLED"
    ) {
        return null;
    }

    const sampleTime =
        parseTrackingTime(
            location.last_seen
        );

    if (sampleTime === null) {
        return null;
    }

    const sample = {
        lat: location.lat,
        lng: location.lng,
        last_seen: sampleTime,
    };

    if (
        !previous ||
        previous.riderId !== riderId
    ) {
        return {
            riderId,
            sample,
            anchor: sample,
            speedKmh: null,
            intervalMs: null,
        };
    }

    if (
        sampleTime <=
        previous.sample.last_seen
    ) {
        return previous;
    }

    const anchor =
        previous.anchor ||
        previous.sample;

    const intervalMs =
        sampleTime - anchor.last_seen;

    if (intervalMs > 60000) {

        return {
            riderId,
            sample,
            anchor: sample,
            speedKmh: null,
            intervalMs: null,
        };
    }

    if (
        intervalMs <
        SPEED_SAMPLE_WINDOW
    ) {
        return {
            ...previous,
            sample,
            anchor,
        };
    }

    return {
        riderId,
        sample,
        anchor: sample,

        speedKmh:
            calculateRiderSpeed(
                anchor,
                sample
            ),

        intervalMs,
    };
}

// ==========================================
// ETA COUNTDOWN
// ==========================================

export function calculateRemainingSeconds(
    snapshot,
    elapsedMilliseconds = 0
) {

    if (!snapshot) {
        return null;
    }

    if (
        snapshot.status === "DELIVERED" ||
        snapshot.eta_source ===
            "AWAITING_CONFIRMATION"
    ) {
        return 0;
    }

    if (
        snapshot.status === "CANCELLED"
    ) {
        return null;
    }

    const eventTime =
        parseTrackingTime(
            snapshot.event_time
        );

    const estimatedDeliveryTime =
        parseTrackingTime(
            snapshot.estimated_delivery_at
        );

    let initialSeconds = null;

    if (
        eventTime !== null &&
        estimatedDeliveryTime !== null
    ) {

        initialSeconds =
            (
                estimatedDeliveryTime -
                eventTime
            ) / 1000;

    } else if (
        Number.isFinite(snapshot.eta_seconds)
    ) {

        initialSeconds =
            snapshot.eta_seconds;

    } else if (
        Number.isFinite(snapshot.eta_minutes)
    ) {

        initialSeconds =
            snapshot.eta_minutes * 60;
    }

    if (initialSeconds === null) {
        return null;
    }

    const elapsedSeconds =
        Math.max(
            0,
            elapsedMilliseconds
        ) / 1000;

    return Math.max(
        0,
        Math.ceil(
            initialSeconds -
            elapsedSeconds
        )
    );
}

// ==========================================
// ETA DISPLAY FORMAT
// ==========================================

export function formatRemainingTime(seconds) {

    if (!Number.isFinite(seconds)) {
        return "—";
    }

    if (seconds <= 0) {
        return "Due now";
    }

    const wholeSeconds =
        Math.ceil(seconds);

    const hours =
        Math.floor(wholeSeconds / 3600);

    const minutes =
        Math.floor(
            (wholeSeconds % 3600) / 60
        );

    const remainingSeconds =
        wholeSeconds % 60;

    if (hours > 0) {
        return `${hours}h ${minutes}m`;
    }

    return `${String(minutes).padStart(2, "0")}:${String(
        remainingSeconds
    ).padStart(2, "0")}`;
}

// ==========================================
// COUNTDOWN ANCHOR RECONCILIATION
// ==========================================

export function reconcileEtaDeadline(
    previous,
    remainingSeconds,
    phase,
    now
) {

    if (!Number.isFinite(remainingSeconds)) {

        return {
            phase,
            deadline: null,
        };
    }

    const proposedDeadline =
        now + Math.max(
            0,
            remainingSeconds
        ) * 1000;

    if (
        !previous ||
        previous.phase !== phase ||
        previous.deadline === null
    ) {

        return {
            phase,
            deadline: proposedDeadline,
        };
    }

    const difference =
        proposedDeadline -
        previous.deadline;

    // Ignore small ETA corrections caused by
    // clock rounding and GPS update timing.

    if (
        Math.abs(difference) <= 8000 &&
        previous.deadline > now
    ) {
        return previous;
    }

    // Preserve material corrections so that
    // genuine delivery delays are not hidden.

    return {
        phase,
        deadline: proposedDeadline,
    };
}

// ==========================================
// LIVE TRACKING METRICS
// ==========================================

export function getLiveMetrics(
    {
        snapshot,
        receivedAt,
        riderSample,
    },
    currentTime,
    connection
) {

    const terminal =
        snapshot?.status === "DELIVERED" ||
        snapshot?.status === "CANCELLED";

    const arrived =
        snapshot?.eta_source ===
        "AWAITING_CONFIRMATION";

    const elapsedMilliseconds =
        Number.isFinite(receivedAt)

            ? Math.max(
                0,
                currentTime - receivedAt
            )

            : 0;

    const stale =
        !terminal &&
        (
            connection !== "live" ||
            elapsedMilliseconds >
                TRACKING_STALE_TIMEOUT
        );

    const eventTime =
        parseTrackingTime(
            snapshot?.event_time
        );

    const estimatedServerTime =
        eventTime === null

            ? Date.now()

            : eventTime +
                elapsedMilliseconds;

    const lastSeen =
        parseTrackingTime(
            snapshot?.rider_location?.last_seen
        );

    const pingAgeMs =
        lastSeen === null

            ? null

            : Math.max(
                0,
                estimatedServerTime -
                    lastSeen
            );

    const riderOnline =
        Boolean(
            snapshot?.rider_location?.online
        ) &&
        !stale &&
        !terminal &&
        pingAgeMs !== null &&
        pingAgeMs <
            RIDER_OFFLINE_TIMEOUT;

    const speedKmh =
        arrived

            ? 0

            : (
                riderOnline &&
                pingAgeMs <= SPEED_STALE_TIMEOUT &&
                riderSample?.riderId ===
                    snapshot?.rider_id

                    ? riderSample?.speedKmh

                    : null
            );

    const remainingSeconds =
        stale

            ? null

            : calculateRemainingSeconds(
                snapshot,
                elapsedMilliseconds
            );

    const distanceKm =
        arrived

            ? 0

            : (
                !stale &&
                Number.isFinite(
                    snapshot?.distance_remaining_km
                )

                    ? Math.max(
                        0,
                        snapshot.distance_remaining_km
                    )

                    : null
            );

    return {
        terminal,
        stale,
        arrived,
        riderOnline,
        speedKmh: speedKmh ?? null,
        remainingSeconds,
        distanceKm,
        pingAgeMs,
    };
}