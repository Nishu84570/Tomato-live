import { useEffect, useState } from "react";

import {
    Check,
    Clock3,
    Store,
    MapPin,
    PackageCheck,
} from "lucide-react";

import { formatRemainingTime } from "../utils/trackingMetrics";

function usePickupCountdown(dueAt, eventTime) {

    const [seconds, setSeconds] = useState(null);

    useEffect(() => {

        const due = Date.parse(dueAt || "");

        if (!Number.isFinite(due)) {

            setSeconds(null);

            return;
        }

        const event = Date.parse(eventTime || "");

        const offset = Number.isFinite(event)
            ? event - Date.now()
            : 0;

        function update() {

            setSeconds(
                Math.max(
                    0,
                    Math.ceil(
                        (due - Date.now() - offset) / 1000
                    )
                )
            );
        }

        update();

        const timer = setInterval(update, 250);

        return () => clearInterval(timer);

    }, [dueAt, eventTime]);

    return seconds;
}

function PickupDistance({ distance, collected }) {

    if (!Number.isFinite(distance)) {

        return null;
    }

    return (
        <div
            style={{
                display: "flex",
                alignItems: "center",
                gap: 13,
                minHeight: 30,
                padding: "0 0 0 23px",
            }}
        >

            <div
                style={{
                    width: 2,
                    minHeight: 30,
                    background: collected
                        ? "#22a06b"
                        : "rgba(148,163,184,0.25)",
                }}
            />

            <span
                style={{
                    display: "inline-flex",
                    alignItems: "center",
                    gap: 5,
                    padding: "4px 9px",
                    fontSize: 11,
                    fontWeight: 700,
                    borderRadius: 20,
                    color: "#38bdf8",
                    background: "rgba(56,189,248,0.09)",
                }}
            >
                <MapPin size={12} />

                ≈ {distance.toFixed(2)} km

            </span>

        </div>
    );
}

function PickupStop({
    stop,
    active,
    cancelled,
    eventTime,
}) {

    const collected =
        Boolean(stop.collected_at) ||
        stop.status === "COLLECTED";

    const waiting =
        !cancelled &&
        !collected &&
        stop.status === "WAITING_FOR_PICKUP";

    const seconds = usePickupCountdown(
        waiting ? stop.pickup_due_at : null,
        eventTime
    );

    const items = Array.isArray(stop.items)
        ? stop.items
        : [];

    const pickedFood = items
        .map(item => `${item.quantity} × ${item.name}`)
        .join(", ");

    let label = "Upcoming pickup";

    if (collected) {
        label = "Food collected";
    } else if (cancelled) {
        label = "Pickup cancelled";
    } else if (waiting) {
        label = "Collecting food...";
    } else if (active && stop.status === "READY") {
        label = "Next pickup";
    } else if (stop.status === "READY") {
        label = "Ready for pickup";
    } else if (stop.status === "PREPARING") {
        label = "Preparing food";
    }

    const state = collected
        ? "complete"
        : active && !cancelled
            ? "current"
            : "waiting";

    const Icon = collected
        ? Check
        : waiting
            ? PackageCheck
            : Store;

    return (
        <div>

            <PickupDistance
                distance={stop.distance_from_previous_km}
                collected={collected}
            />

            <div
                className={`tracking-timeline-item ${state}`}
                style={{
                    minHeight: 62,
                    marginBottom: 0,
                    display: "flex",
                    gap: 16,
                    alignItems: "flex-start",
                }}
                aria-current={active ? "step" : undefined}
            >

                <span
                    className="tracking-timeline-icon"
                    style={{
                        flexShrink: 0,
                    }}
                >
                    <Icon size={21} />
                </span>

                <div
                    style={{
                        flex: 1,
                        minWidth: 0,
                        display: "grid",
                        gap: 5,
                        padding: "5px 0",
                    }}
                >

                    <strong>
                        {stop.restaurant_name}
                    </strong>

                    <span>
                        Pickup {stop.stop_no} · {label}
                    </span>

                    {collected && pickedFood && (

                        <small
                            style={{
                                color: "#22a06b",
                                fontWeight: 650,
                                lineHeight: 1.6,
                                overflowWrap: "anywhere",
                            }}
                        >
                            ({pickedFood})
                        </small>

                    )}

                    {waiting && (

                        <div
                            style={{
                                display: "inline-flex",
                                alignItems: "center",
                                flexWrap: "wrap",
                                gap: 8,
                                color: "#f59e0b",
                                fontSize: 12,
                                fontWeight: 700,
                            }}
                        >

                            <Clock3 size={15} />

                            {seconds === null

                                ? "Pickup in progress"

                                : seconds > 0

                                    ? `Pickup remaining: ${
                                        formatRemainingTime(seconds)
                                    }`

                                    : "Completing pickup..."
                            }

                            <small>
                                0 km/h
                            </small>

                        </div>

                    )}

                </div>

            </div>

        </div>
    );
}

export default function PickupTimeline({ snapshot }) {

    const stops = Array.isArray(snapshot?.pickup_stops)

        ? [...snapshot.pickup_stops].sort(
            (first, second) =>
                first.stop_no - second.stop_no
        )

        : [];

    if (stops.length === 0) {

        return null;
    }

    const completed = stops.filter(
        stop =>
            stop.collected_at ||
            stop.status === "COLLECTED"
    ).length;

    const cancelled =
        snapshot.status === "CANCELLED";

    const percentage =
        completed / stops.length * 100;

    return (
        <section className="tracking-card">

            <div className="tracking-section-heading">

                <h2>Restaurant pickups</h2>

                <span>
                    {completed} / {stops.length}
                </span>

            </div>

            <div
                role="progressbar"
                aria-label="Restaurant pickups completed"
                aria-valuemin={0}
                aria-valuemax={stops.length}
                aria-valuenow={completed}
                style={{
                    height: 4,
                    background: "rgba(148,163,184,0.15)",
                    borderRadius: 20,
                    overflow: "hidden",
                    marginBottom: 20,
                }}
            >

                <div
                    style={{
                        width: `${percentage}%`,
                        height: "100%",
                        borderRadius: 20,
                        background:
                            "linear-gradient(90deg,#10b981,#34d399)",
                        transition: "width 500ms ease",
                    }}
                />

            </div>

            <div
                style={{
                    display: "flex",
                    flexDirection: "column",
                    gap: 4,
                }}
            >

                {stops.map(stop => (

                    <PickupStop

                        key={stop.stop_no}

                        stop={stop}

                        active={
                            !cancelled &&
                            stop.stop_no ===
                                snapshot.current_stop_number
                        }

                        cancelled={cancelled}

                        eventTime={snapshot.event_time}
                    />

                ))}

            </div>

            {completed === stops.length && (

                <div
                    style={{
                        display: "flex",
                        gap: 8,
                        alignItems: "center",
                        color: "#22a06b",
                        marginTop: 16,
                        fontSize: 13,
                        fontWeight: 650,
                    }}
                >

                    <Check size={17} />

                    All restaurant pickups completed

                </div>

            )}

        </section>
    );
}