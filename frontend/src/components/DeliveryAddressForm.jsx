import { useEffect, useRef, useState } from "react";

import {
    ArrowRight,
    CheckCircle2,
    LoaderCircle,
    LocateFixed,
    MapPin
} from "lucide-react";

import api from "../api/client";

import "../styles/components/DeliveryAddressForm.css";

export default function DeliveryAddressForm({
    address,
    setAddress,
    location,
    setLocation,
    busy,
    onContinue
}) {
    const [places, setPlaces] = useState([]);
    const [selected, setSelected] = useState(0);
    const [lookupPin, setLookupPin] = useState("");
    const [loading, setLoading] = useState(false);
    const [gpsLoading, setGpsLoading] = useState(false);
    const [message, setMessage] = useState("");

    const gpsRequest = useRef(0);

    const isIndia =
        address.country.trim().toLowerCase() === "india";

    useEffect(() => {
        if (!lookupPin) {
            setLoading(false);
            return;
        }

        const controller = new AbortController();
        let active = true;

        setLoading(true);
        setMessage("");

        const timer = setTimeout(async () => {
            try {
                const response = await api.get(
                    `/wallet/postal/${lookupPin}`,
                    { signal: controller.signal }
                );

                if (!active) return;

                const results = response.data;

                if (!Array.isArray(results) || !results.length) {
                    throw new Error("Postal code not found");
                }

                const first = results[0];

                setPlaces(results);
                setSelected(0);

                setAddress(previous => ({
                    ...previous,
                    locality: first.locality,
                    city: first.city,
                    state: first.state,
                    country: first.country
                }));

                setLocation({
                    latitude: first.latitude,
                    longitude: first.longitude,
                    source: "PIN"
                });

            } catch {
                if (!active) return;

                setPlaces([]);
                setLocation(null);

                setMessage(
                    "Automatic lookup unavailable. Fill your address manually."
                );

            } finally {
                if (active) setLoading(false);
            }
        }, 450);

        return () => {
            active = false;
            clearTimeout(timer);
            controller.abort();
        };
    }, [lookupPin, setAddress, setLocation]);

    useEffect(() => {
        return () => {
            gpsRequest.current++;
        };
    }, []);

    function invalidateLocation() {
        gpsRequest.current++;

        setGpsLoading(false);
        setLocation(null);
        setPlaces([]);
        setLookupPin("");
        setLoading(false);
        setMessage("");
    }

    function updateField(key, value) {
        if (["locality", "city", "state", "country"].includes(key)) {
            invalidateLocation();
        }

        setAddress(previous => ({
            ...previous,
            [key]: value
        }));

        if (
            key === "country" &&
            value.trim().toLowerCase() === "india" &&
            /^[1-9]\d{5}$/.test(address.postalCode)
        ) {
            setLookupPin(address.postalCode);
        }
    }

    function changePostalCode(value) {
        const next = isIndia
            ? value.replace(/\D/g, "").slice(0, 6)
            : value.toUpperCase().slice(0, 16);

        invalidateLocation();

        setAddress(previous => ({
            ...previous,
            postalCode: next
        }));

        if (isIndia && /^[1-9]\d{5}$/.test(next)) {
            setLookupPin(next);
            setLoading(true);
        }
    }

    function useLocality(index) {
        const place = places[index];

        if (!place) return;

        setSelected(index);

        setAddress(previous => ({
            ...previous,
            locality: place.locality,
            city: place.city,
            state: place.state,
            country: place.country
        }));

        setLocation({
            latitude: place.latitude,
            longitude: place.longitude,
            source: "PIN"
        });
    }

    function detectGps() {
        if (!navigator.geolocation) {
            setMessage("GPS is not supported on this device.");
            return;
        }

        const request = ++gpsRequest.current;

        setLookupPin("");
        setLoading(false);
        setGpsLoading(true);
        setMessage("");

        navigator.geolocation.getCurrentPosition(
            position => {
                if (gpsRequest.current !== request) return;

                setLocation({
                    latitude: position.coords.latitude,
                    longitude: position.coords.longitude,
                    source: "GPS"
                });

                setGpsLoading(false);
            },
            () => {
                if (gpsRequest.current !== request) return;

                setGpsLoading(false);

                setMessage(
                    "GPS unavailable. You can continue with demo delivery."
                );
            },
            {
                enableHighAccuracy: true,
                timeout: 10000,
                maximumAge: 0
            }
        );
    }

    return (
        <form
            className="cs-form da-form"
            onSubmit={event => {
                event.preventDefault();

                if (!busy && !loading && !gpsLoading) {
                    onContinue();
                }
            }}
        >
            <h2>
                <MapPin size={24} />
                Delivery address
            </h2>

            <fieldset disabled={busy}>
                <label>
                    House / Flat / Street address

                    <textarea
                        required
                        maxLength={300}
                        placeholder="House number, street and landmark"
                        value={address.addressLine}
                        onChange={event =>
                            updateField("addressLine", event.target.value)
                        }
                    />
                </label>

                <label>
                    Country

                    <input
                        required
                        maxLength={100}
                        autoComplete="country-name"
                        placeholder="Enter country"
                        value={address.country}
                        onChange={event =>
                            updateField("country", event.target.value)
                        }
                    />
                </label>

                <label>
                    {isIndia ? "PIN code" : "Postal code"}

                    <div className="da-pin-input">
                        <input
                            required
                            inputMode={isIndia ? "numeric" : "text"}
                            maxLength={isIndia ? 6 : 16}
                            minLength={isIndia ? 6 : 2}
                            pattern={isIndia ? "[1-9][0-9]{5}" : undefined}
                            autoComplete="postal-code"
                            placeholder={
                                isIndia
                                    ? "Enter six-digit PIN code"
                                    : "Enter postal code"
                            }
                            value={address.postalCode}
                            onChange={event =>
                                changePostalCode(event.target.value)
                            }
                        />

                        {loading && (
                            <LoaderCircle
                                className="da-spinner"
                                size={20}
                            />
                        )}

                        {!loading && location?.source === "PIN" && (
                            <CheckCircle2
                                className="da-verified"
                                size={20}
                            />
                        )}
                    </div>
                </label>

                {loading && (
                    <div className="da-loading" role="status">
                        <LoaderCircle
                            className="da-spinner"
                            size={18}
                        />

                        <span>Detecting your location...</span>

                        <div className="da-loading-line" />
                    </div>
                )}

                {places.length > 1 && (
                    <label>
                        Select post office

                        <select
                            value={selected}
                            onChange={event =>
                                useLocality(Number(event.target.value))
                            }
                        >
                            {places.map((place, index) => (
                                <option key={index} value={index}>
                                    {place.locality} — {place.city}
                                </option>
                            ))}
                        </select>
                    </label>
                )}

                <label>
                    Locality / Area

                    <input
                        required
                        maxLength={150}
                        value={address.locality}
                        placeholder="Enter your locality"
                        onChange={event =>
                            updateField("locality", event.target.value)
                        }
                    />
                </label>

                <div className="cs-grid">
                    <label>
                        City / District

                        <input
                            required
                            maxLength={150}
                            autoComplete="address-level2"
                            value={address.city}
                            placeholder="Enter city"
                            onChange={event =>
                                updateField("city", event.target.value)
                            }
                        />
                    </label>

                    <label>
                        State

                        <input
                            required
                            maxLength={150}
                            autoComplete="address-level1"
                            value={address.state}
                            placeholder="Enter state"
                            onChange={event =>
                                updateField("state", event.target.value)
                            }
                        />
                    </label>
                </div>

                {location && !loading && (
                    <div className="da-location-found" role="status">
                        <CheckCircle2 size={21} />

                        <div>
                            <strong>
                                {location.source === "GPS"
                                    ? "GPS location selected"
                                    : "PIN code location detected"}
                            </strong>

                            <small>
                                {location.source === "GPS"
                                    ? "Using your device's coordinates"
                                    : "Address automatically filled"}
                            </small>
                        </div>
                    </div>
                )}

                {message && (
                    <p className="da-note" role="status">
                        {message}
                    </p>
                )}

                <button
                    type="button"
                    className="cs-secondary da-gps"
                    disabled={gpsLoading || loading}
                    onClick={detectGps}
                >
                    {gpsLoading ? (
                        <LoaderCircle className="da-spinner" size={18} />
                    ) : (
                        <LocateFixed size={18} />
                    )}

                    {gpsLoading
                        ? "Detecting GPS..."
                        : "Use current GPS location"}
                </button>

                

                
            </fieldset>

            <button
                type="submit"
                className="cs-primary"
                disabled={busy || loading || gpsLoading}
            >
                {busy ? (
                    <>
                        <LoaderCircle
                            className="da-spinner"
                            size={18}
                        />
                        Finding restaurant...
                    </>
                ) : (
                    <>
                        Continue to payment
                        <ArrowRight size={18} />
                    </>
                )}
            </button>
        </form>
    );
}