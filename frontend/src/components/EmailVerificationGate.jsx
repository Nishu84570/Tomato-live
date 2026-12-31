import { useAuth as useWorldAuth } from "../context/AuthContext";
import worldEmailApi from "../api/client";

import { useEffect, useRef, useState } from "react";
import { ShieldCheck, Mail, LoaderCircle } from "lucide-react";

import api from "../api/client";
import "../styles/pages/EmailVerification.css";

const MESSAGES = {
    QUOTA_EXHAUSTED: "Today's email sending capacity has been reached. Please try again later.",
    INVALID_CODE: "Incorrect verification code. Please try again.",
    EXPIRED: "This code has expired. Request a new code.",
    LOCKED: "Too many incorrect attempts. Request a new code.",
    COOLDOWN: "Please wait at least 60 seconds before requesting another code.",
    DAILY_LIMIT: "Daily verification limit reached. Try again tomorrow.",
    UNAVAILABLE: "Email verification is unavailable for this account.",
    DISABLED: "Email verification is not enabled.",
};

function VerificationDialog({ user, onVerified, onDismiss }) {

    const dialogRef = useRef(null);

    const [code, setCode] = useState("");
    const [busy, setBusy] = useState(false);
    const [message, setMessage] = useState("");
    const [error, setError] = useState("");
    const [resendAt, setResendAt] = useState(0);
    const [now, setNow] = useState(Date.now());

    const remaining = Math.max(
        0,
        Math.ceil((resendAt - now) / 1000)
    );

    useEffect(() => {

        const dialog = dialogRef.current;

        if (dialog && !dialog.open) {
            dialog.showModal();
        }

        return () => {
            if (dialog?.open) {
                dialog.close();
            }
        };

    }, []);

    useEffect(() => {

        if (resendAt <= Date.now()) {
            return;
        }

        const timer = setInterval(() => {
            const time = Date.now();

            setNow(time);

            if (time >= resendAt) {
                clearInterval(timer);
            }
        }, 1000);

        return () => clearInterval(timer);

    }, [resendAt]);

    function handleError(exception) {

        const status = exception.response?.data?.status;

        setError(
            MESSAGES[status]
            || "Unable to complete verification. Please try again."
        );

        if (status === "COOLDOWN") {
            const time = Date.now();
            setNow(time);
            setResendAt(time + 60000);
        }
    }

    async function requestCode() {

        if (busy || remaining > 0) {
            return;
        }

        setBusy(true);
        setError("");
        setMessage("");

        try {

            const { data } = await api.post(
                "/auth/email/request"
            );

            if (data.status === "ALREADY_VERIFIED") {
                onVerified();
                return;
            }

            const time = Date.now();

            setNow(time);
            setResendAt(time + 60000);

            setMessage(
                "Verification code requested. Check your inbox and spam folder."
            );

        } catch (exception) {

            handleError(exception);

        } finally {

            setBusy(false);
        }
    }

    async function verifyCode(event) {

        event.preventDefault();

        if (busy || !/^[0-9]{6}$/.test(code)) {
            return;
        }

        setBusy(true);
        setError("");
        setMessage("");

        try {

            const { data } = await api.post(
                "/auth/email/verify",
                { code }
            );

            if (
                data.status === "VERIFIED"
                || data.status === "ALREADY_VERIFIED"
            ) {

                onVerified();

            } else {

                setError("Verification could not be completed.");
            }

        } catch (exception) {

            handleError(exception);

        } finally {

            setBusy(false);
        }
    }

    return (
        <dialog
            ref={dialogRef}
            className="tomato-email-dialog"
            aria-labelledby="tomato-email-heading"
            onCancel={(event) => {
                event.preventDefault();
                // Verification cannot be dismissed with Escape.
            }}
        >
            <div className="tomato-email-icon">
                <ShieldCheck size={36} strokeWidth={1.8} />
            </div>

            <h2 id="tomato-email-heading">
                Verify your email
            </h2>

            <p className="tomato-email-description">
                Enter the six-digit code sent to your email address.
            </p>

            <div className="tomato-email-address">
                <Mail size={17} />
                <span>{user.email}</span>
            </div>

            <form onSubmit={verifyCode}>

                <label htmlFor="tomato-email-code">
                    Verification code
                </label>

                <input
                    id="tomato-email-code"
                    name="code"
                    value={code}
                    onChange={(event) =>
                        setCode(
                            event.target.value
                                .replace(/[^0-9]/g, "")
                                .slice(0, 6)
                        )
                    }
                    inputMode="numeric"
                    autoComplete="one-time-code"
                    maxLength={6}
                    pattern="[0-9]{6}"
                    placeholder="000000"
                    required
                    autoFocus
                    disabled={busy}
                    className="tomato-email-code"
                />

                {error && (
                    <p className="tomato-email-error" role="alert">
                        {error}
                    </p>
                )}

                {message && (
                    <p className="tomato-email-message" role="status">
                        {message}
                    </p>
                )}

                <button
                    type="submit"
                    className="tomato-email-verify"
                    disabled={busy || code.length !== 6}
                >
                    {busy && (
                        <LoaderCircle
                            size={18}
                            className="tomato-email-spinner"
                        />
                    )}

                    Verify email
                </button>
            </form>

            <button
                type="button"
                className="tomato-email-resend"
                disabled={busy || remaining > 0}
                onClick={requestCode}
            >
                {remaining > 0
                    ? `Request another code in ${remaining}s`
                    : "Send or resend code"
                }
            </button>

            <p className="tomato-email-hint">
                The code expires within 10 minutes. Never share it with anyone.
            </p>

            <button
                type="button"
                className="tomato-email-dismiss"
                onClick={onDismiss}
                disabled={busy}
            >
                Sign out
            </button>
        </dialog>
    );
}

export default function EmailVerificationGate({
    user,
    children,
}) {

    const { logout } = useWorldAuth();

    const [state, setState] = useState("CHECKING");
    const [retryKey, setRetryKey] = useState(0);

    useEffect(() => {

        if (!user?.id || user.world !== "REAL") {
            return;
        }

        const controller = new AbortController();
        let active = true;

        setState("CHECKING");

        worldEmailApi.get("/auth/email/status", {
            signal: controller.signal,
        })
            .then(({ data }) => {

                if (!active) return;

                if (data?.verified === true) {
                    setState("VERIFIED");
                } else if (data?.required === true) {
                    setState("UNVERIFIED");
                } else {
                    setState("BLOCKED");
                }
            })
            .catch(() => {
                if (active && !controller.signal.aborted) {
                    setState("BLOCKED");
                }
            });

        return () => {
            active = false;
            controller.abort();
        };

    }, [user?.id, user?.world, retryKey]);

    if (user?.world !== "REAL") {
        return children ?? null;
    }

    if (state === "VERIFIED") {
        return children ?? null;
    }

    if (state === "UNVERIFIED") {
        return (
            <VerificationDialog
                user={user}
                onVerified={() => {
                    setState("CHECKING");
                    setRetryKey(value => value + 1);
                }}
                onDismiss={() => void logout()}
            />
        );
    }

    return (
        <main
            style={{
                minHeight: "100dvh",
                display: "grid",
                placeItems: "center",
                padding: 24,
                background: "#111521",
                color: "#f8fafc",
                textAlign: "center",
            }}
        >
            <div style={{ maxWidth: 420 }}>
                <ShieldCheck size={42} color="#fb7185" />

                <h2>
                    {state === "CHECKING"
                        ? "Checking your account"
                        : "Verification unavailable"}
                </h2>

                <p>
                    {state === "CHECKING"
                        ? "Please wait while we verify your account."
                        : "Secure account verification is required to enter Real World."}
                </p>

                {state === "BLOCKED" && (
                    <button
                        type="button"
                        onClick={() => setRetryKey(value => value + 1)}
                        style={{ margin: 12, padding: 12 }}
                    >
                        Try again
                    </button>
                )}

                <button
                    type="button"
                    onClick={() => void logout()}
                    style={{ margin: 12, padding: 12 }}
                >
                    Sign out
                </button>
            </div>
        </main>
    );
}
