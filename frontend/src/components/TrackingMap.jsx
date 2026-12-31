import {
    useEffect,
    useMemo,
    useRef,
    useState,
} from "react";

import L from "leaflet";
import { Moon, Sun } from "lucide-react";

import {
    MapContainer,
    Marker,
    Popup,
    Polyline,
    TileLayer,
    Tooltip,
    useMap,
} from "react-leaflet";

import {
    Bike,
    Crosshair,
    Home,
    MapPin,
    Store,
    PackageCheck,
} from "lucide-react";

import api from "../api/client";

import {
    isValidLocation,
    isTrackingTerminal,
} from "../api/tracking";

import "leaflet/dist/leaflet.css";
import "../styles/components/TrackingMap.css";

// ==========================================
// CONFIGURATION
// ==========================================

const RESTAURANT_REFRESH_MS = 15000;
const RESTAURANT_PAGE_SIZE = 100;

const MAP_MODE_STORAGE_KEY =
    "tomato_tracking_map_mode";

// ==========================================
// MAP PREFERENCE
// ==========================================

function readMapMode() {
    try {
        return localStorage.getItem(
            MAP_MODE_STORAGE_KEY
        ) === "delivery"
            ? "delivery"
            : "all";
    } catch {
        return "all";
    }
}

function saveMapMode(mode) {
    try {
        localStorage.setItem(
            MAP_MODE_STORAGE_KEY,
            mode
        );
    } catch {
        // Storage unavailable.
    }
}

// ==========================================
// MAP ICONS
// ==========================================

const restaurantSvg = `
    <svg xmlns="http://www.w3.org/2000/svg"
        width="23" height="23"
        viewBox="0 0 24 24"
        fill="none"
        stroke="#ffffff"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round">
        <path d="M3 2v7a4 4 0 0 0 8 0V2"/>
        <path d="M7 2v20"/>
        <path d="M21 2c-4 2-5 7-5 11h5"/>
        <path d="M21 2v20"/>
    </svg>
`;

const homeSvg = `
    <svg xmlns="http://www.w3.org/2000/svg"
        width="23" height="23"
        viewBox="0 0 24 24"
        fill="none"
        stroke="#ffffff"
        stroke-width="2.1"
        stroke-linecap="round"
        stroke-linejoin="round">
        <path d="m3 10 9-7 9 7"/>
        <path d="M5 9v11h14V9"/>
        <path d="M9 20v-7h6v7"/>
    </svg>
`;

const riderSvg = `
    <svg xmlns="http://www.w3.org/2000/svg"
        width="26" height="26"
        viewBox="0 0 24 24"
        fill="none"
        stroke="#ffffff"
        stroke-width="1.9"
        stroke-linecap="round"
        stroke-linejoin="round">
        <circle cx="5" cy="17" r="4"/>
        <circle cx="19" cy="17" r="4"/>
        <path d="M5 17 10 7h5l4 10"/>
        <path d="M10 7 7 3H4"/>
        <path d="M10 7h5"/>
        <path d="m9 10 4 7h6"/>
    </svg>
`;

const collectedSvg = `
    <svg xmlns="http://www.w3.org/2000/svg"
        width="23" height="23"
        viewBox="0 0 24 24"
        fill="none"
        stroke="#ffffff"
        stroke-width="2.5"
        stroke-linecap="round"
        stroke-linejoin="round">
        <path d="m5 12 4 4L19 6"/>
    </svg>
`;

function createMapIcon(
    type,
    svg,
    size,
    moving = false
) {
    return L.divIcon({
        className: "tomato-map-marker",

        html: `
            <div class="tomato-map-pin ${type}">
                ${
                    moving
                        ? '<div class="tomato-rider-pulse"></div>'
                        : ""
                }

                <span class="tomato-marker-glyph">
                    ${svg}
                </span>
            </div>
        `,

        iconSize: [size, size],
        iconAnchor: [size / 2, size / 2],
        popupAnchor: [0, -size / 2],
        tooltipAnchor: [0, -size / 2],
    });
}

const restaurantIcon = createMapIcon(
    "restaurant",
    restaurantSvg,
    43
);

const otherRestaurantIcon = createMapIcon(
    "other-restaurant",
    restaurantSvg,
    33
);

const collectedRestaurantIcon = createMapIcon(
    "delivery",
    collectedSvg,
    37
);

const destinationIcon = createMapIcon(
    "delivery",
    homeSvg,
    43
);

const liveRiderIcon = createMapIcon(
    "rider moving",
    riderSvg,
    46,
    true
);

const stoppedRiderIcon = createMapIcon(
    "rider stopped",
    riderSvg,
    46
);

// ==========================================
// LOCATION UTILITIES
// ==========================================

function getPosition(location) {
    return isValidLocation(location)
        ? [location.lat, location.lng]
        : null;
}

function samePosition(first, second) {
    if (!first || !second) {
        return false;
    }

    return (
        Math.abs(first[0] - second[0]) < 0.000001 &&
        Math.abs(first[1] - second[1]) < 0.000001
    );
}

function isCollected(stop) {
    return (
        stop?.status === "COLLECTED" ||
        Boolean(stop?.collected_at)
    );
}

function removeDuplicatePoints(points) {
    return points.filter(
        (point, index) =>
            index === 0 ||
            !samePosition(point, points[index - 1])
    );
}

// ==========================================
// LOAD AVAILABLE RESTAURANTS
// ==========================================

function useMapRestaurants() {
    const [restaurants, setRestaurants] =
        useState([]);

    useEffect(() => {
        const controller = new AbortController();

        let disposed = false;
        let timer;

        async function load() {
            try {
                const results = [];
                let offset = 0;

                while (!disposed && offset <= 10000) {
                    const response = await api.get(
                        "/catalog/restaurants",
                        {
                            params: {
                                limit: RESTAURANT_PAGE_SIZE,
                                offset,
                            },
                            signal: controller.signal,
                        }
                    );

                    if (!Array.isArray(response.data)) {
                        break;
                    }

                    results.push(...response.data);

                    if (
                        response.data.length <
                        RESTAURANT_PAGE_SIZE
                    ) {
                        break;
                    }

                    offset += RESTAURANT_PAGE_SIZE;
                }

                if (!disposed) {
                    const unique = new Map();

                    for (const restaurant of results) {
                        if (
                            restaurant.id &&
                            isValidLocation(restaurant)
                        ) {
                            unique.set(
                                restaurant.id,
                                restaurant
                            );
                        }
                    }

                    setRestaurants(
                        Array.from(unique.values())
                    );
                }
            } catch {
                // Preserve previously loaded restaurants.
            } finally {
                if (!disposed) {
                    timer = setTimeout(
                        load,
                        RESTAURANT_REFRESH_MS
                    );
                }
            }
        }

        load();

        return () => {
            disposed = true;
            controller.abort();
            clearTimeout(timer);
        };
    }, []);

    return restaurants;
}

// ==========================================
// AUTOMATIC MAP VIEWPORT
// ==========================================

function MapViewport({
    stops,
    delivery,
    rider,
    restaurants,
    mode,
    fitVersion,
}) {
    const map = useMap();

    const fitKeyRef = useRef(null);
    const manualRef = useRef(false);
    const automaticRef = useRef(false);

    const [viewportRevision, setViewportRevision] =
        useState(0);

    useEffect(() => {
        function markManual() {
            if (!automaticRef.current) {
                manualRef.current = true;
            }
        }

        map.on("dragstart zoomstart", markManual);

        return () => {
            map.off("dragstart zoomstart", markManual);
        };
    }, [map]);

    useEffect(() => {
        if (typeof ResizeObserver === "undefined") {
            return;
        }

        let previousSize = "";

        const observer = new ResizeObserver(() => {
            map.invalidateSize({
                pan: false,
                animate: false,
            });

            const size = map.getSize();
            const key = `${size.x}:${size.y}`;

            if (key !== previousSize) {
                previousSize = key;
                setViewportRevision(value => value + 1);
            }
        });

        observer.observe(map.getContainer());

        return () => observer.disconnect();
    }, [map]);

    useEffect(() => {

        // STEP 82E: Always prioritize the current delivery area.

        const activePoints = [
            ...stops.map(getPosition),
            delivery,
            rider,
        ].filter(Boolean);

        const points = activePoints.length
            ? activePoints
            : restaurants.map(getPosition).filter(Boolean);

        if (!points.length) {
            return;
        }

        const size = map.getSize();

        if (size.x < 100 || size.y < 100) {
            return;
        }

        const fitKey = [
            mode,
            fitVersion,
            viewportRevision,
            stops.map(stop => `${stop.lat}:${stop.lng}`).join("|"),
            delivery?.join(","),
            Boolean(rider),
            activePoints.length
                ? ""
                : points.map(point => point.join(",")).join("|"),
        ].join(":");

        const needsFit = fitKeyRef.current !== fitKey;

        if (needsFit) {
            manualRef.current = false;
        } else {
            if (manualRef.current || !rider) {
                return;
            }

            if (map.getBounds().pad(-0.08).contains(rider)) {
                return;
            }
        }

        automaticRef.current = true;

        try {
            if (points.length === 1) {
                map.setView(points[0], 16, {
                    animate: false,
                });
            } else {
                map.fitBounds(
                    L.latLngBounds(points),
                    {
                        padding: [
                            Math.min(60, Math.max(18, size.x * 0.1)),
                            Math.min(65, Math.max(20, size.y * 0.1)),
                        ],
                        maxZoom: 17,
                        animate: false,
                    }
                );
            }

            fitKeyRef.current = fitKey;

        } finally {
            automaticRef.current = false;
        }

    }, [
        map,
        stops,
        delivery,
        rider,
        restaurants,
        mode,
        fitVersion,
        viewportRevision,
    ]);

    return null;
}

// ==========================================
// ANIMATED RIDER MARKER
// ==========================================

function AnimatedRiderMarker({
    location,
    online,
    stale,
    stationary,
    arrived,
    assignmentPending,
    riderName,
}) {
    const markerRef = useRef(null);

    const [sprites, setSprites] = useState(null);
    const [heading, setHeading] = useState(0);

    useEffect(() => {
        let active = true;

        import("./TrackingRiderModel")
            .then(module => module.getTrackingRiderSprites())
            .then(result => {
                if (active) setSprites(result);
            })
            .catch(() => {
                // Keep the original marker if WebGL is unavailable.
            });

        return () => { active = false; };
    }, []);


    const initialPositionRef = useRef([
        location.lat,
        location.lng,
    ]);

    const lastMovementTimeRef = useRef(
        performance.now()
    );

    const targetLat = location.lat;
    const targetLng = location.lng;

    useEffect(() => {
        const marker = markerRef.current;

        if (!marker) {
            return;
        }

        const now = performance.now();

        const interval =
            now - lastMovementTimeRef.current;

        lastMovementTimeRef.current = now;

        const target = L.latLng(
            targetLat,
            targetLng
        );

        const current = marker.getLatLng();

        const distance = current.distanceTo(target);

        if (distance > .08 && online && !stale &&
            !stationary && !arrived && !assignmentPending) {

            const east = (
                (target.lng - current.lng + 540) % 360 - 180
            ) * Math.cos(current.lat * Math.PI / 180);

            const north = target.lat - current.lat;

            const angle = Math.atan2(north, east);

            setHeading(
                (Math.round(angle / (Math.PI / 4)) + 8) % 8
            );
        }

        const reducedMotion = window.matchMedia?.(
            "(prefers-reduced-motion: reduce)"
        )?.matches;

        // Assignment indicator and pickup wait stay fixed.

        if (
            assignmentPending ||
            stationary ||
            arrived ||
            !online ||
            stale ||
            reducedMotion ||
            interval > 15000 ||
            distance < 0.08
        ) {
            marker.setLatLng(target);
            return;
        }

        const duration = Math.min(
            5000,
            Math.max(300, interval * 0.98)
        );

        const deltaLat =
            target.lat - current.lat;

        const deltaLng =
            (
                (
                    target.lng -
                    current.lng +
                    540
                ) % 360
            ) - 180;

        const startedAt = performance.now();

        let frameId;
        let cancelled = false;

        function animate(timestamp) {
            if (cancelled) {
                return;
            }

            const progress = Math.max(
                0,
                Math.min(
                    1,
                    (timestamp - startedAt) / duration
                )
            );

            const lat =
                current.lat + deltaLat * progress;

            const lng =
                (
                    (
                        current.lng +
                        deltaLng * progress +
                        540
                    ) % 360
                ) - 180;

            marker.setLatLng([lat, lng]);

            if (progress < 1) {
                frameId = requestAnimationFrame(
                    animate
                );
            } else {
                marker.setLatLng(target);
            }
        }

        frameId = requestAnimationFrame(animate);

        return () => {
            cancelled = true;
            cancelAnimationFrame(frameId);
        };
    }, [
        targetLat,
        targetLng,
        online,
        stale,
        stationary,
        arrived,
        assignmentPending,
    ]);

    const moving =
        online &&
        !stale &&
        !stationary &&
        !arrived &&
        !assignmentPending;

    const riderModelIcon = useMemo(() => {
        if (!sprites) return null;

        const image = stationary || arrived
            ? sprites.parked[heading]
            : sprites.riding[heading];

        return L.divIcon({
            className: "tomato-map-marker tomato-3d-rider-marker",
            html: `<img src="${image}" alt="" draggable="false" />`,
            iconSize: [88, 88],
            iconAnchor: [44, 61],
            popupAnchor: [0, -48],
            tooltipAnchor: [0, -35]
        });
    }, [sprites, heading, stationary, arrived]);

    let label = "Rider";

    let description =
        "Live rider location";

    if (assignmentPending) {
        label = "Rider assigned";

        description =
            "Pickup pending. This marker indicates the pickup restaurant, not the rider's current GPS location.";

    } else if (arrived) {
        label = "Rider arrived";

        description =
            "Waiting for delivery confirmation";

    } else if (stationary) {
        label = "Picking up food";

        description =
            "Collecting food · 0 km/h";

    } else if (!moving) {
        label = "Rider";

        description =
            "Last known rider location";
    }

    return (
        <Marker
            ref={markerRef}
            position={initialPositionRef.current}
            icon={riderModelIcon || (moving ? liveRiderIcon : stoppedRiderIcon)}
            zIndexOffset={1500}
        >
            <Tooltip
                permanent
                direction="right"
                offset={[25, 0]}
                opacity={1}
                className="tracking-map-label rider-label"
            >
                {label}
            </Tooltip>

            <Popup>
                <strong>
                    {riderName || "Delivery partner"}
                </strong>

                <p>{description}</p>
            </Popup>
        </Marker>
    );
}

// ==========================================
// MAIN TRACKING MAP
// ==========================================

export default function TrackingMap({
    snapshot,
    stale = false,
    riderOnline: liveRiderStatus,
    arrived: arrivedProp = false,
}) {
    const [fitVersion, setFitVersion] =
        useState(0);

    const [mode, setMode] =
        useState(readMapMode);

    const [nightMap, setNightMap] = useState(() => {
    try {
        const saved = localStorage.getItem(
            "tomato_tracking_map_theme"
        );

        if (saved === "dark") return true;
        if (saved === "light") return false;
    } catch {
        // Storage unavailable.
    }

    return typeof document !== "undefined"
        && document.documentElement.dataset.theme === "dark";
});

useEffect(() => {
    try {
        localStorage.setItem(
            "tomato_tracking_map_theme",
            nightMap ? "dark" : "light"
        );
    } catch {
        // Storage unavailable.
    }
}, [nightMap]);

    const restaurants = useMapRestaurants();

    const terminal =
        isTrackingTerminal(snapshot);

    const delivered =
        snapshot?.status === "DELIVERED";

    const cancelled =
        snapshot?.status === "CANCELLED";

    const assigned =
        Boolean(snapshot?.rider_id);

    const pickedUp =
        snapshot?.status === "PICKED_UP";

    const arrived =
        !terminal &&
        pickedUp &&
        (
            arrivedProp ||
            Boolean(snapshot?.arrived_at) ||
            snapshot?.eta_source ===
                "AWAITING_CONFIRMATION"
        );

    const waiting =
        assigned &&
        !terminal &&
        !arrived &&
        snapshot?.pickup_waiting === true;

    // ======================================
    // ORDER COORDINATES
    // ======================================

    const pickupLat = snapshot?.pickup?.lat;
    const pickupLng = snapshot?.pickup?.lng;

    const deliveryLat = snapshot?.delivery?.lat;
    const deliveryLng = snapshot?.delivery?.lng;

    const pickup = useMemo(
        () => getPosition({
            lat: pickupLat,
            lng: pickupLng,
        }),
        [pickupLat, pickupLng]
    );

    const delivery = useMemo(
        () => getPosition({
            lat: deliveryLat,
            lng: deliveryLng,
        }),
        [deliveryLat, deliveryLng]
    );

    // ======================================
    // SINGLE AND MULTIPLE RESTAURANTS
    // ======================================

    const stops = useMemo(() => {
        const route = Array.isArray(
            snapshot?.pickup_stops
        )
            ? snapshot.pickup_stops
            : [];

        const validStops = route
            .filter(stop => getPosition(stop))
            .sort(
                (first, second) =>
                    Number(first.stop_no) -
                    Number(second.stop_no)
            );

        if (validStops.length > 0) {
            return validStops;
        }

        // Legacy single-restaurant order.

        if (!pickup) {
            return [];
        }

        return [
            {
                stop_no: 1,

                restaurant_id:
                    snapshot?.restaurant_id,

                restaurant_name:
                    snapshot?.restaurant_name ||
                    "Selected restaurant",

                lat: pickup[0],
                lng: pickup[1],

                status:
                    pickedUp || delivered
                        ? "COLLECTED"
                        : waiting
                            ? "WAITING_FOR_PICKUP"
                            : "READY",
            },
        ];
    }, [
        snapshot?.pickup_stops,
        snapshot?.restaurant_id,
        snapshot?.restaurant_name,
        pickup,
        pickedUp,
        delivered,
        waiting,
    ]);

    const remainingStops = useMemo(
        () => stops.filter(
            stop => !isCollected(stop)
        ),
        [stops]
    );

    const collectedStops = useMemo(
        () => stops.filter(isCollected),
        [stops]
    );

    const firstStop =
        stops[0] || null;

    const currentStop =
        remainingStops.find(
            stop =>
                Number(stop.stop_no) ===
                Number(snapshot?.current_stop_number)
        ) ||
        remainingStops[0] ||
        null;

    const firstPickupCompleted =
        collectedStops.length > 0;

    // ======================================
    // DELIVERY STATE
    // ======================================

    /*
     * Assignment indicator becomes visible
     * immediately at the first pickup restaurant.
     *
     * Actual movement towards the first restaurant
     * is not displayed.
     */

    const assignmentPending =
        assigned &&
        !terminal &&
        !arrived &&
        !pickedUp &&
        !waiting &&
        !firstPickupCompleted;

    const collectingFood =
        assigned &&
        !terminal &&
        waiting;

    const travellingBetweenRestaurants =
        assigned &&
        !terminal &&
        !arrived &&
        !waiting &&
        firstPickupCompleted &&
        remainingStops.length > 0 &&
        snapshot?.status === "READY";

    const delivering =
        assigned &&
        !terminal &&
        !arrived &&
        pickedUp;

    // IMPORTANT: Display immediately after assignment.

    const showRider =
        assigned &&
        !terminal &&
        (
            assignmentPending ||
            collectingFood ||
            travellingBetweenRestaurants ||
            delivering ||
            arrived
        );

    // ======================================
    // RIDER DISPLAY LOCATION
    // ======================================

    let riderLocation =
        showRider
            ? snapshot?.rider_location
            : null;

    /*
     * Phase 1:
     * Rider assigned, pickup pending.
     *
     * Show an assignment indicator at the
     * first restaurant, not the pre-pickup GPS.
     */

    // Preserve actual backend rider coordinates before pickup.

    /*
     * Phase 2:
     * Backend-confirmed restaurant pickup wait.
     */

    if (
        collectingFood &&
        currentStop &&
        getPosition(currentStop)
    ) {
        riderLocation = {
            ...snapshot?.rider_location,

            lat: currentStop.lat,
            lng: currentStop.lng,
        };
    }

    /*
     * Phase 3:
     * Between restaurants or final delivery.
     *
     * Use actual backend rider coordinates.
     */

    /*
     * Phase 4:
     * Customer destination reached.
     *
     * Pin rider at destination until OTP verified.
     */

    if (showRider && arrived && delivery) {
        riderLocation = {
            ...snapshot?.rider_location,

            lat: delivery[0],
            lng: delivery[1],
        };
    }

    const riderLat = riderLocation?.lat;
    const riderLng = riderLocation?.lng;

    const rider = useMemo(
        () => getPosition({
            lat: riderLat,
            lng: riderLng,
        }),
        [riderLat, riderLng]
    );

    const riderOnline =
        showRider &&
        Boolean(
            liveRiderStatus ??
            riderLocation?.online
        ) &&
        !stale;

    // ======================================
    // AVAILABLE RESTAURANTS
    // ======================================

    const otherRestaurants = useMemo(() => {
        return restaurants.filter(restaurant => {
            return !stops.some(stop => {
                const sameId =
                    stop.restaurant_id &&
                    stop.restaurant_id === restaurant.id;

                return (
                    sameId ||
                    samePosition(
                        getPosition(stop),
                        getPosition(restaurant)
                    )
                );
            });
        });
    }, [restaurants, stops]);

    const visibleOtherRestaurants =
        mode === "all"
            ? otherRestaurants
            : [];

    // ======================================
    // REMAINING DELIVERY ROUTE
    // ======================================

    const routePoints = useMemo(() => {
        if (terminal || arrived || cancelled) {
            return [];
        }

        const points = [];

        // Route starts at the displayed rider
        // or pickup restaurant.

        if (showRider && rider) {
            points.push(rider);
        }

        if (!pickedUp) {
            remainingStops.forEach(stop => {
                const position = getPosition(stop);

                if (position) {
                    points.push(position);
                }
            });
        }

        if (
            points.length === 0 &&
            pickedUp &&
            pickup
        ) {
            points.push(pickup);
        }

        if (delivery) {
            points.push(delivery);
        }

        return removeDuplicatePoints(points);
    }, [
        terminal,
        arrived,
        cancelled,
        showRider,
        rider,
        pickedUp,
        remainingStops,
        pickup,
        delivery,
    ]);

    const center =
        delivery ||
        pickup ||
        rider ||
        getPosition(firstStop);

    // ======================================
    // MAP STATUS
    // ======================================

    let mapDescription =
        "Available restaurants and your destination";

    if (delivered) {
        mapDescription =
            "Your delivery is complete";

    } else if (cancelled) {
        mapDescription =
            "Order cancelled";

    } else if (arrived) {
        mapDescription =
            "Rider has reached your destination";

    } else if (collectingFood) {
        mapDescription =
            `Collecting food from ${
                currentStop?.restaurant_name ||
                "restaurant"
            } — 0 km/h`;

    } else if (travellingBetweenRestaurants) {
        mapDescription =
            `Heading to ${
                currentStop?.restaurant_name ||
                "next restaurant"
            }`;

    } else if (delivering) {
        mapDescription =
            "Your food is on the way";

    } else if (assignmentPending) {
        mapDescription = rider && riderOnline
            ? "Rider heading to the pickup restaurant"
            : "Waiting for live rider location";
    }

    // ======================================
    // MAP MODE
    // ======================================

    function changeMapMode(nextMode) {
        if (
            nextMode !== "all" &&
            nextMode !== "delivery"
        ) {
            return;
        }

        saveMapMode(nextMode);

        setMode(nextMode);

        setFitVersion(value => value + 1);
    }

    // ======================================
    // EMPTY STATE
    // ======================================

    if (!center) {
        return (
            <div className="tomato-tracking-map-empty">

                <MapPin size={42} />

                <h3>Location unavailable</h3>

                <p>
                    Waiting for delivery coordinates.
                </p>

            </div>
        );
    }

    // ======================================
    // MAP INTERFACE
    // ======================================

    return (
        <section className="tomato-tracking-map-card">

            <div className="tomato-map-header">

                <div>
                    <h2>Delivery map</h2>

                    <p>{mapDescription}</p>
                </div>

                <div className="tomato-map-view-controls">

                    <button
                        type="button"
                        aria-pressed={mode === "all"}
                        className={`tomato-map-fit ${
                            mode === "all"
                                ? "selected"
                                : ""
                        }`}
                        onClick={() =>
                            changeMapMode("all")
                        }
                    >
                        <Store size={15} />

                        All restaurants
                    </button>

                    <button
                        type="button"
                        aria-pressed={mode === "delivery"}
                        className={`tomato-map-fit ${
                            mode === "delivery"
                                ? "selected"
                                : ""
                        }`}
                        onClick={() =>
                            changeMapMode("delivery")
                        }
                    >
                        <Crosshair size={15} />

                        Focus delivery
                    </button>

                    <button
                        type="button"
                        aria-pressed={nightMap}
                        className="tomato-map-fit tomato-map-appearance"
                        onClick={() => setNightMap(value => !value)}
                    >
                        {nightMap ? <Sun size={15} /> : <Moon size={15} />}
                        {nightMap ? "Day map" : "Night map"}
                    </button>

                </div>

            </div>

            <div className={`tomato-map-wrapper ${nightMap ? "tomato-map-night" : "tomato-map-day"}`}>

                {(arrived || delivered) && (
                    <div className="tomato-map-arrival-status">

                        <PackageCheck size={18} />

                        {delivered
                            ? "Delivery completed"
                            : "Rider arrived at your destination"}

                    </div>
                )}

                {collectingFood && (
                    <div className="tomato-map-arrival-status">

                        <Store size={18} />

                        Rider stopped for food pickup

                    </div>
                )}

                <MapContainer
                    key={snapshot?.order_id}
                    center={center}
                    zoom={15}
                    scrollWheelZoom={false}
                    zoomControl={true}
                    className="tomato-leaflet-map"
                >

                    <TileLayer
                        url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
                        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
                        maxZoom={19}
                    />

                    <MapViewport
                        stops={stops}
                        delivery={delivery}
                        rider={rider}
                        restaurants={restaurants}
                        mode={mode}
                        fitVersion={fitVersion}
                    />

                    {/* Restaurant-to-customer route */}

                    {routePoints.length >= 2 && (
                        <Polyline
                            positions={routePoints}
                            pathOptions={{
                                className: "tomato-premium-route",
                                color: "#2563eb",
                                weight: 4,
                                opacity: 0.85,
                                dashArray: "9 7",
                                lineCap: "round",
                            }}
                        />
                    )}

                    {/* Other available restaurants */}

                    {visibleOtherRestaurants.map(
                        restaurant => (
                            <Marker
                                key={`available-${restaurant.id}`}
                                position={[
                                    restaurant.lat,
                                    restaurant.lng,
                                ]}
                                icon={otherRestaurantIcon}
                                zIndexOffset={-100}
                            >

                                <Tooltip
                                    direction="top"
                                    opacity={1}
                                    className="tracking-map-label other-restaurant-label"
                                >
                                    {restaurant.name}
                                </Tooltip>

                                <Popup>
                                    <strong>
                                        {restaurant.name}
                                    </strong>

                                    <p>
                                        Available restaurant
                                    </p>

                                    <small>
                                        {restaurant.availableItems ?? 0}
                                        {" "}available menu items
                                    </small>
                                </Popup>

                            </Marker>
                        )
                    )}

                    {/* Order pickup restaurants */}

                    {stops.map(stop => {
                        const collected =
                            isCollected(stop);

                        const current =
                            !terminal &&
                            currentStop?.stop_no ===
                                stop.stop_no;

                        const items =
                            Array.isArray(stop.items)
                                ? stop.items
                                : [];

                        return (
                            <Marker
                                key={`pickup-${stop.stop_no}`}
                                position={[
                                    stop.lat,
                                    stop.lng,
                                ]}
                                icon={
                                    collected
                                        ? collectedRestaurantIcon
                                        : restaurantIcon
                                }
                                zIndexOffset={
                                    current ? 600 : 500
                                }
                            >

                                <Tooltip
                                    permanent
                                    direction="top"
                                    opacity={1}
                                    offset={[0, -4]}
                                    className="tracking-map-label restaurant-label"
                                >
                                    {stop.restaurant_name}
                                </Tooltip>

                                <Popup>
                                    <strong>
                                        {stop.restaurant_name}
                                    </strong>

                                    <p>
                                        Pickup {stop.stop_no}
                                    </p>

                                    <p>
                                        {collected
                                            ? "Food collected"
                                            : current && collectingFood
                                                ? "Collecting food"
                                                : current
                                                    ? "Current pickup"
                                                    : "Upcoming pickup"}
                                    </p>

                                    {collected &&
                                        items.map(
                                            (item, index) => (
                                                <div
                                                    key={
                                                        item.menu_item_id ||
                                                        index
                                                    }
                                                >
                                                    {item.quantity}
                                                    {" × "}
                                                    {item.name}
                                                </div>
                                            )
                                        )}

                                </Popup>

                            </Marker>
                        );
                    })}

                    {/* Destination marker */}

                    {delivery && (
                        <Marker
                            position={delivery}
                            icon={destinationIcon}
                            zIndexOffset={500}
                        >

                            <Tooltip
                                permanent
                                direction="bottom"
                                opacity={1}
                                offset={[0, 48]}
                                className="tracking-map-label destination-label"
                            >
                                {arrived || delivered
                                    ? "Destination reached"
                                    : "Your destination"}
                            </Tooltip>

                            <Popup>
                                <strong>
                                    Your destination
                                </strong>

                                <p>
                                    Customer delivery location.
                                </p>
                            </Popup>

                        </Marker>
                    )}

                    {/* Rider visible immediately after assignment */}

                    {showRider && rider && riderLocation && (
                        <AnimatedRiderMarker
                            key={`${
                                snapshot?.order_id
                            }-${
                                snapshot?.rider_id
                            }`}
                            location={riderLocation}
                            online={riderOnline}
                            stale={stale}
                            stationary={collectingFood}
                            arrived={arrived}
                            assignmentPending={false}
                            riderName={snapshot?.rider_name}
                        />
                    )}

                </MapContainer>

            </div>

            {/* MAP LEGEND */}

            <div className="tomato-map-legend">

                {routePoints.length >= 2 && (
                    <div>
                        <span className="tomato-route-legend" />
                        Estimated delivery path
                    </div>
                )}

                {mode === "all" && (
                    <div>
                        <Store
                            size={17}
                            className="legend-other-restaurant"
                        />

                        Available restaurants
                    </div>
                )}

                <div>
                    <Store
                        size={17}
                        className="legend-restaurant"
                    />

                    Pickup restaurant
                </div>

                <div>
                    <Home
                        size={17}
                        className="legend-delivery"
                    />

                    Destination
                </div>

                {showRider && (
                    <div>
                        <Bike
                            size={17}
                            className="legend-rider"
                        />

                        {arrived
                            ? "Waiting for confirmation"
                            : assignmentPending ? (rider && riderOnline ? "Heading to pickup" : "Waiting for rider location")
                                : collectingFood
                                    ? "Pickup in progress"
                                    : "Live rider"}
                    </div>
                )}

                {(arrived || delivered) && (
                    <div>
                        <PackageCheck
                            size={17}
                            className="legend-delivery"
                        />

                        {delivered
                            ? "Delivered"
                            : "Rider arrived"}
                    </div>
                )}

            </div>

        </section>
    );
}