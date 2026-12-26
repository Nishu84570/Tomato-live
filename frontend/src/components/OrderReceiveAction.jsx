import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    LoaderCircle,
    PackageCheck,
} from "lucide-react";

import {
    getDeliveryConfirmation,
} from "../api/tracking";

import {
    getApiError,
} from "../api/client";

import DeliveryOtpDialog from "./DeliveryOtpDialog";

import "../styles/pages/TrackingPage.css";
import "../styles/pages/TrackingRefinement.css";


function errorMessage(error) {

    const message = getApiError(error);

    return typeof message === "string"
        ? message
        : error?.message ||
            "Unable to confirm delivery.";

}


// =====================================================
// RECEIVE ORDER USING EXISTING TRACKING OTP POPUP
// =====================================================

export default function OrderReceiveAction({
    orderId,
    onReceived,
    disabled = false,
}) {

    const [open, setOpen] =
        useState(false);

    const [confirmation, setConfirmation] =
        useState(null);

    const [loading, setLoading] =
        useState(false);

    const [error, setError] =
        useState("");


    const mounted = useRef(true);

    const actionLock = useRef(false);

    const requestRef = useRef(null);


    // =================================================
    // COMPONENT LIFECYCLE
    // =================================================

    useEffect(() => {

        mounted.current = true;

        return () => {

            mounted.current = false;

            requestRef.current?.abort();

        };

    }, []);


    // =================================================
    // LOAD DELIVERY CONFIRMATION
    // =================================================

    async function openReceiveDialog() {

        if (actionLock.current) {

            return;

        }


        actionLock.current = true;

        setLoading(true);

        setError("");


        requestRef.current?.abort();


        const controller =
            new AbortController();

        requestRef.current = controller;


        try {

            const result =
                await getDeliveryConfirmation(
                    orderId,
                    controller.signal
                );


            if (
                !mounted.current ||
                controller.signal.aborted
            ) {

                return;

            }


            // The order may have been received in another tab.

            if (
                result?.verified === true &&
                result?.status === "DELIVERED"
            ) {

                onReceived?.(result);

                return;

            }


            if (result?.deadlinePassed || result?.expiredAt || result?.status === "CANCELLED") {
                throw new Error("Delivery confirmation has expired.");
            }

            // Do not open the OTP popup before arrival.

            if (result?.arrived !== true) {

                throw new Error(
                    "Your rider has not reached the destination yet."
                );

            }


            setConfirmation(result);

            setOpen(true);

        } catch (exception) {

            if (
                mounted.current &&
                !controller.signal.aborted
            ) {

                setError(
                    errorMessage(exception)
                );

            }

        } finally {

            actionLock.current = false;

            if (
                mounted.current &&
                !controller.signal.aborted
            ) {

                setLoading(false);

            }

        }

    }


    // =================================================
    // CONFIRMED DELIVERY
    // =================================================

    function handleVerified(result) {

        if (
            result?.verified !== true ||
            result?.status !== "DELIVERED"
        ) {

            return;

        }


        setConfirmation(result);

        setOpen(false);

        setError("");


        onReceived?.(result);

    }


    function closeDialog() {

        setOpen(false);

        setConfirmation(null);

    }


    // =================================================
    // COMPONENT UI
    // =================================================

    return (
        <>

            <button
                type="button"
                className="order-receive-action"
                disabled={disabled || loading || open}
                onClick={openReceiveDialog}
            >

                {loading ? (

                    <LoaderCircle
                        size={17}
                        className="orders-spin"
                    />

                ) : (

                    <PackageCheck size={17} />

                )}


                {loading
                    ? "Checking..."
                    : "Receive Order"}

            </button>


            {error && (

                <span
                    className="order-receive-inline-error"
                    role="alert"
                >

                    {error}

                </span>

            )}


            {open && (

                <div className="tracking-page order-otp-popup-host">

                    <DeliveryOtpDialog
                        open={open}
                        confirmation={confirmation}
                        orderId={orderId}
                        onClose={closeDialog}
                        onVerified={handleVerified}
                    />

                </div>

            )}

        </>
    );

}