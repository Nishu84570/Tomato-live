import L from "leaflet";

import {
    Marker,
    Tooltip,
    Popup,
} from "react-leaflet";


// =====================================================
// STATIONARY RIDER ICON
// =====================================================

const arrivedIcon = L.divIcon({

    className: "tomato-map-marker",

    html: `

        <div style="
            position: relative;
            width: 44px;
            height: 44px;
            display: grid;
            place-items: center;
            background: #2563eb;
            border: 3px solid white;
            border-radius: 50%;
            box-sizing: border-box;
            box-shadow: 0 3px 12px rgba(0,0,0,0.25);
        ">

            <svg
                width="25"
                height="25"
                viewBox="0 0 24 24"
                fill="none"
                stroke="white"
                stroke-width="1.8"
                stroke-linecap="round"
                stroke-linejoin="round"
            >

                <circle cx="5.5" cy="17.5" r="4"/>

                <circle cx="18.5" cy="17.5" r="4"/>

                <path d="M5.5 17.5 10 9l4 8.5H5.5"/>

                <path d="M14 17.5 18.5 9"/>

                <path d="M16 6h3l-1 3"/>

                <path d="M8 9h4"/>

            </svg>

            <div style="
                position: absolute;
                width: 2px;
                height: 24px;
                background: #2563eb;
                top: 100%;
                left: 50%;
                transform: translateX(-50%);
            "></div>

        </div>

    `,

    iconSize: [44, 44],

    iconAnchor: [22, 66],

    popupAnchor: [0, -68],
});


// =====================================================
// ARRIVED RIDER MARKER
// =====================================================

export default function ArrivedRiderMarker({
    snapshot,
    arrived = false,
}) {

    if (!snapshot) {

        return null;
    }


    // Remove rider after successful delivery.

    if (
        snapshot.status === "DELIVERED" ||
        snapshot.status === "CANCELLED"
    ) {

        return null;
    }


    // Show only when the rider has actually arrived.

    const waitingForConfirmation = Boolean(

        arrived ||

        snapshot.arrived_at ||

        snapshot.eta_source ===
            "AWAITING_CONFIRMATION"
    );

    if (!waitingForConfirmation) {

        return null;
    }


    // Always use destination coordinates instead of
    // subsequent rider GPS pings.

    const lat =
        snapshot.delivery?.lat;

    const lng =
        snapshot.delivery?.lng;

    if (
        !Number.isFinite(lat) ||
        !Number.isFinite(lng) ||
        lat < -90 ||
        lat > 90 ||
        lng < -180 ||
        lng > 180
    ) {

        return null;
    }


    return (

        <Marker

            position={[lat, lng]}

            icon={arrivedIcon}

            zIndexOffset={1500}

        >

            <Tooltip

                permanent

                direction="right"

                offset={[25, -42]}

            >

                <span style={{

                    color: "#2563eb",

                    fontWeight: 700,

                    fontSize: 12,

                }}>

                    Rider arrived

                </span>

            </Tooltip>


            <Popup>

                <strong>

                    {snapshot.rider_name ||
                        "Delivery partner"}

                </strong>

                <p>
                    Your parcel has arrived.
                </p>

                <p>
                    Waiting for OTP confirmation.
                </p>

            </Popup>

        </Marker>

    );
}