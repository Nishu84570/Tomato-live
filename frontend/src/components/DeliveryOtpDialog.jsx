import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    ArrowRight,
    LoaderCircle,
    LockKeyhole,
    PackageCheck,
    ShieldCheck,
    X,
    XCircle,
} from "lucide-react";

import {
    verifyDeliveryOtp,
} from "../api/tracking";

import {
    getApiError,
} from "../api/client";

import { useDeliveryConfirmationCountdown, formatConfirmationTime } from "../hooks/useDeliveryConfirmationCountdown";


// =====================================================
// DELIVERY OTP DIALOG
// =====================================================

export default function DeliveryOtpDialog({
    open,
    confirmation,
    orderId,
    onClose,
    onVerified,
}) {

    const dialogRef = useRef(null);

    const requestRef = useRef(null);


    const [otp, setOtp] =
        useState("");

    const [busy, setBusy] =
        useState(false);

    const [error, setError] =
        useState("");


    // =================================================
    // OPEN AND CLOSE DIALOG
    // =================================================

    useEffect(() => {

        const dialog =
            dialogRef.current;

        if (!dialog) {
            return;
        }

        if (open && !dialog.open) {

            setOtp("");

            setError("");

            dialog.showModal();

        } else if (!open && dialog.open) {

            dialog.close();
        }

    }, [open]);


    useEffect(() => {

        return () =>
            requestRef.current?.abort();

    }, []);


    // =================================================
    // VERIFY DELIVERY OTP
    // =================================================

    const remaining = useDeliveryConfirmationCountdown(confirmation);
    const expired = remaining === 0;

    async function handleVerify(event) {

        event.preventDefault();

        if (
            otp.length !== 6 ||
            busy || expired ||
            !confirmation?.otp
        ) {

            return;
        }

        const controller =
            new AbortController();

        requestRef.current =
            controller;

        setBusy(true);

        setError("");


        try {

            const response =
                await verifyDeliveryOtp(

                    orderId,

                    otp,

                    controller.signal

                );


            if (
                response?.verified &&
                response?.status === "DELIVERED"
            ) {

                onVerified(response);

                onClose();

            } else {

                setError(

                    "Delivery could not be confirmed. Please try again."

                );
            }

        } catch (exception) {

            if (!controller.signal.aborted) {

                setError(
                    getApiError(exception)
                );

                setOtp("");
            }

        } finally {

            if (!controller.signal.aborted) {

                setBusy(false);
            }
        }
    }


    const otpAvailable =
        !expired && Boolean(confirmation?.otp);


    // =================================================
    // DIALOG RENDER
    // =================================================

    return (

        <dialog

            ref={dialogRef}

            className="delivery-otp-dialog"

            aria-labelledby="delivery-otp-title"

            onCancel={event => {

                event.preventDefault();

                if (!busy) {

                    onClose();
                }
            }}

            onClick={event => {

                if (
                    event.target === dialogRef.current &&
                    !busy
                ) {

                    onClose();
                }
            }}

        >

            <div className="delivery-otp-content">

                <div className="delivery-otp-hero">

                    <button

                        type="button"

                        className="delivery-otp-close"

                        aria-label="Close verification"

                        disabled={busy}

                        onClick={onClose}

                    >

                        <X size={21} />

                    </button>


                    <div className="delivery-otp-symbol">

                        <PackageCheck

                            size={37}

                            strokeWidth={1.7}

                        />

                        <span>

                            <ShieldCheck size={17} />

                        </span>

                    </div>


                    <div className="delivery-otp-arrived">

                        <span />

                        Rider has arrived

                    </div>


                    <h2 id="delivery-otp-title">

                        Your food is here!

                    </h2>


                    <p>

                        Confirm that you have received your parcel.

                    </p>

                </div>


                <form

                    className="delivery-otp-body"

                    onSubmit={handleVerify}

                >

                    <div className="delivery-otp-description">

                        <div className="delivery-otp-lock">

                            <LockKeyhole size={22} />

                        </div>

                        <div>

                            <h3>
                                Delivery verification
                            </h3>

                            <p>

                                Enter the six-digit delivery code.

                            </p>

                        </div>

                    </div>


                    <div className={`delivery-confirmation-countdown ${remaining !== null && remaining <= 60 ? "urgent" : ""}`}>
                        <strong>{expired ? "Confirmation time expired" : formatConfirmationTime(remaining)}</strong>
                        <span>Confirm within 10 minutes of arrival. If the deadline expires, the order is cancelled and the simulated payment is not refunded.</span>
                    </div>

                    <div className="delivery-demo-code">

                        <span>

                            Your demo delivery code

                        </span>


                        {otpAvailable ? (

                            <strong>

                                {confirmation.otp}

                            </strong>

                        ) : expired ? (
                            <strong>Expired</strong>
                        ) : (

                            <div className="delivery-code-loading">

                                <LoaderCircle

                                    size={18}

                                    className="tracking-spin"

                                />

                                Loading code...

                            </div>

                        )}


                        <small>

                            Order #{orderId.slice(0, 8).toUpperCase()}

                        </small>

                    </div>


                    <label

                        className="delivery-otp-label"

                        htmlFor="delivery-otp-input"

                    >

                        Enter verification code

                    </label>


                    <div className="delivery-otp-field">

                        <div

                            className="delivery-otp-boxes"

                            aria-hidden="true"

                        >

                            {Array.from(

                                { length: 6 },

                                (_, index) => (

                                    <span

                                        key={index}

                                        className={[

                                            "delivery-otp-digit",

                                            otp[index]
                                                ? "filled"
                                                : "",

                                            index === otp.length
                                                ? "active"
                                                : "",

                                        ].join(" ")}

                                    >

                                        {otp[index] || "·"}

                                    </span>

                                )

                            )}

                        </div>


                        <input

                            id="delivery-otp-input"

                            className="delivery-otp-input"

                            type="text"

                            inputMode="numeric"

                            autoComplete="one-time-code"

                            maxLength={6}

                            pattern="[0-9]{6}"

                            value={otp}

                            disabled={busy || expired}

                            aria-invalid={Boolean(error)}

                            aria-describedby={

                                error

                                    ? "delivery-otp-error"

                                    : undefined

                            }

                            onChange={event => {

                                setOtp(

                                    event.target.value

                                        .replace(/\D/g, "")

                                        .slice(0, 6)

                                );

                                setError("");
                            }}

                            onPaste={event => {

                                event.preventDefault();

                                setOtp(

                                    event.clipboardData

                                        .getData("text")

                                        .replace(/\D/g, "")

                                        .slice(0, 6)

                                );

                                setError("");
                            }}

                            required

                        />

                    </div>


                    {error && (

                        <div

                            className="delivery-otp-error"

                            id="delivery-otp-error"

                            role="alert"

                        >

                            <XCircle size={18} />

                            {error}

                        </div>

                    )}


                    <button

                        className="delivery-otp-submit"

                        type="submit"

                        disabled={

                            otp.length !== 6 ||

                            busy ||

                            !otpAvailable

                        }

                    >

                        {busy ? (

                            <LoaderCircle

                                size={21}

                                className="tracking-spin"

                            />

                        ) : (

                            <ShieldCheck size={21} />

                        )}


                        {busy

                            ? "Verifying delivery..."

                            : expired ? "Confirmation expired" : "Verify & Receive Parcel"}


                        {!busy && (

                            <ArrowRight size={18} />

                        )}

                    </button>


                    <div className="delivery-otp-footer">

                        <ShieldCheck size={15} />

                        Verification completes your order.

                    </div>

                </form>

            </div>

        </dialog>

    );
}