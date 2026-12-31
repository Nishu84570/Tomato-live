import { useEffect, useRef, useState } from "react";

import {
    ShieldCheck, Mail, KeyRound, Eye, EyeOff,
    X, CircleCheck, LoaderCircle
} from "lucide-react";

import api from "../api/client";
import "../styles/pages/PasswordRecovery.css";

export default function PasswordRecovery({
    initialEmail = "",
    disabled = false,
    onReset
}) {

    const dialogRef = useRef(null);
    const requestRef = useRef(false);
    const resendDeadlines = useRef(new Map());

    const [enabled, setEnabled] = useState(false);
    const [phase, setPhase] = useState("email");

    const [email, setEmail] = useState("");
    const [code, setCode] = useState("");
    const [resetToken, setResetToken] = useState("");

    const [password, setPassword] = useState("");
    const [confirmation, setConfirmation] = useState("");
    const [visible, setVisible] = useState(false);

    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [now, setNow] = useState(() => Date.now());

    const deadline = resendDeadlines.current.get(
        email.trim().toLowerCase()
    ) || 0;

    const remaining = Math.max(
        0,
        Math.ceil((deadline - now) / 1000)
    );

    useEffect(() => {

        const controller = new AbortController();

        api.get("/auth/password-reset/status", {
            skipAuth: true,
            signal: controller.signal
        }).then(response => {
            if (!controller.signal.aborted) {
                setEnabled(response.data?.enabled === true);
            }
        }).catch(() => {});

        return () => controller.abort();

    }, []);

    useEffect(() => {

        if (!deadline || deadline <= Date.now()) return;

        const timer = window.setInterval(() => {

            const currentTime = Date.now();

            setNow(currentTime);

            if (currentTime >= deadline) {
                window.clearInterval(timer);
            }

        }, 1000);

        return () => window.clearInterval(timer);

    }, [deadline]);

    function updateRecoveryEmail(value) {

        setEmail(value);
        setNow(Date.now());
    }

function clearSecrets() {
        setCode("");
        setResetToken("");
        setPassword("");
        setConfirmation("");
        setVisible(false);
        setError("");
    }

    function startAgain() {

        clearSecrets();

        updateRecoveryEmail("");

        setPhase("email");
    }

    function openDialog() {

        clearSecrets();

        if (phase !== "otp") {
            setPhase("email");
            updateRecoveryEmail(initialEmail);
        }

        dialogRef.current?.showModal();
    }

    function closeDialog() {

        if (!requestRef.current) {
            dialogRef.current?.close();
        }
    }

    function handleClose() {

        clearSecrets();

        if (phase === "password" || phase === "success") {
            setPhase("email");
        }
    }

    async function execute(action) {

        if (requestRef.current) return;

        requestRef.current = true;
        setBusy(true);
        setError("");

        try {

            await action();

        } catch (exception) {

            const status = exception.response?.status;
            const result = exception.response?.data?.status;

            if (status === 429) {

                setError("Too many requests. Please try again later.");

            } else if (
                phase === "password" &&
                result === "INVALID_OR_EXPIRED"
            ) {

                startAgain();

                setError(
                    "Your reset session has expired. Request a new code."
                );

            } else if (phase === "otp" && status === 400) {

                setError("Invalid or expired verification code.");

            } else if (result === "SAME_AS_CURRENT_PASSWORD") {

                setError(
                    "Your new password must be different from your current password."
                );

            } else if (result === "INVALID_PASSWORD") {

                setError("Please choose a valid new password.");

            } else {

                setError("Unable to complete the request. Please try again.");
            }

        } finally {

            requestRef.current = false;
            setBusy(false);
        }
    }

    function requestCode(event) {

        event?.preventDefault();

        if (
            (resendDeadlines.current.get(
                email.trim().toLowerCase()
            ) || 0) > Date.now()
        ) return;

        execute(async () => {

            const response = await api.post(
                "/auth/password-reset/request",
                { email: email.trim() },
                { skipAuth: true }
            );

            if (response.data?.status !== "ACCEPTED") {
                throw new Error("Unexpected response");
            }

            clearSecrets();
            setPhase("otp");

            const expiresAt = Date.now() + 60000;

            const key = email.trim().toLowerCase();

            for (const [address, expiry] of resendDeadlines.current) {
                if (expiry <= Date.now()) {
                    resendDeadlines.current.delete(address);
                }
            }

            resendDeadlines.current.set(key, expiresAt);

            setNow(Date.now());
        });
    }

    function verifyOtp(event) {

        event.preventDefault();

        if (!/^[0-9]{6}$/.test(code)) {
            setError("Enter the six-digit verification code.");
            return;
        }

        execute(async () => {

            const response = await api.post(
                "/auth/password-reset/verify",
                {
                    email: email.trim(),
                    code
                },
                { skipAuth: true }
            );

            if (
                response.data?.status !== "VERIFIED" ||
                !/^[A-Za-z0-9_-]{43}$/.test(
                    response.data?.resetToken || ""
                )
            ) {
                throw new Error("Unexpected verification response");
            }

            setResetToken(response.data.resetToken);
            setCode("");
            setPhase("password");
        });
    }

    function changePassword(event) {

        event.preventDefault();

        if (!resetToken) {
            setError("Verify your OTP first.");
            return;
        }

        if (
            password.length < 8 ||
            !password.trim() ||
            new TextEncoder().encode(password).length > 72
        ) {
            setError("Use at least 8 characters and no more than 72 bytes.");
            return;
        }

        if (password !== confirmation) {
            setError("Passwords do not match.");
            return;
        }

        execute(async () => {

            const response = await api.post(
                "/auth/password-reset/confirm",
                {
                    email: email.trim(),
                    resetToken,
                    newPassword: password
                },
                { skipAuth: true }
            );

            if (response.data?.status !== "RESET") {
                throw new Error("Unexpected response");
            }

            clearSecrets();
            setPhase("success");

            onReset?.();
        });
    }

    if (!enabled) return null;

    const titles = {
        email: "Forgot your password?",
        otp: "Verify your email",
        password: "Create a new password",
        success: "Password reset successful"
    };

    const descriptions = {
        email: "Enter your registered email address.",
        otp: "Enter the six-digit code sent to your email if your account is eligible.",
        password: "Your email is verified. Choose a new password.",
        success: "You can now sign in with your new password."
    };

    return (
        <>
            <div className="ta-recovery-link-row">
                <button
                    type="button"
                    className="ta-recovery-link"
                    onClick={openDialog}
                    disabled={disabled}
                >
                    Forgot password?
                </button>
            </div>

            <dialog
                ref={dialogRef}
                className="ta-recovery-dialog"
                aria-labelledby="recovery-title"
                onClose={handleClose}
                onCancel={event => {
                    if (requestRef.current) event.preventDefault();
                }}
            >
                <button
                    type="button"
                    className="ta-recovery-close"
                    onClick={closeDialog}
                    disabled={busy}
                    aria-label="Close"
                >
                    <X size={20} />
                </button>

                <div className={
                    "ta-recovery-icon" +
                    (phase === "success" || phase === "password"
                        ? " success" : "")
                }>
                    {phase === "success"
                        ? <CircleCheck size={34} />
                        : phase === "password"
                            ? <KeyRound size={34} />
                            : <ShieldCheck size={34} />
                    }
                </div>

                <h2 id="recovery-title">
                    {titles[phase]}
                </h2>

                <p className="ta-recovery-description">
                    {descriptions[phase]}
                </p>

                {error && (
                    <div className="ta-recovery-error" role="alert">
                        {error}
                    </div>
                )}

                {phase === "email" && (
                    <form
                        className="ta-recovery-form"
                        onSubmit={requestCode}
                    >
                        <label htmlFor="recovery-email">
                            Email address
                        </label>

                        <div className="ta-recovery-input">
                            <Mail size={19} />

                            <input
                                id="recovery-email"
                                type="email"
                                autoComplete="email"
                                placeholder="you@example.com"
                                maxLength={254}
                                value={email}
                                required
                                disabled={busy}
                                onChange={e => updateRecoveryEmail(e.target.value)}
                            />
                        </div>

                        <button
                            className="ta-recovery-primary"
                            type="submit"
                            disabled={busy || remaining > 0}
                        >
                            {busy && <LoaderCircle size={18} className="ta-auth-spin" />}

                            {remaining > 0
                                ? `Try again in ${remaining}s`
                                : "Send verification code"}
                        </button>
                    </form>
                )}

                {phase === "otp" && (
                    <form
                        className="ta-recovery-form"
                        onSubmit={verifyOtp}
                    >
                        <div className="ta-recovery-email">
                            <Mail size={17} />
                            <span>{email}</span>
                        </div>

                        <label htmlFor="recovery-code">
                            Verification code
                        </label>

                        <input
                            id="recovery-code"
                            className="ta-recovery-otp"
                            inputMode="numeric"
                            autoComplete="one-time-code"
                            pattern="[0-9]{6}"
                            maxLength={6}
                            placeholder="000000"
                            value={code}
                            required
                            disabled={busy}
                            onChange={e => setCode(
                                e.target.value.replace(/\D/g, "").slice(0, 6)
                            )}
                        />

                        <button
                            type="submit"
                            className="ta-recovery-primary"
                            disabled={busy || code.length !== 6}
                        >
                            {busy && <LoaderCircle size={18} className="ta-auth-spin" />}
                            Verify OTP
                        </button>

                        <button
                            type="button"
                            className="ta-recovery-link"
                            onClick={requestCode}
                            disabled={busy || remaining > 0}
                        >
                            {remaining > 0
                                ? `Resend code in ${remaining}s`
                                : "Resend code"}
                        </button>

                        <button
                            type="button"
                            className="ta-recovery-link"
                            onClick={startAgain}
                            disabled={busy}
                        >
                            Change email address
                        </button>
                    </form>
                )}

                {phase === "password" && (
                    <form
                        className="ta-recovery-form"
                        onSubmit={changePassword}
                    >
                        <div
                            className="ta-recovery-email"
                            style={{ color: "#16a34a" }}
                        >
                            <CircleCheck size={19} />
                            Email verified successfully
                        </div>

                        <label htmlFor="recovery-password">
                            New password
                        </label>

                        <div className="ta-recovery-input">
                            <KeyRound size={18} />

                            <input
                                id="recovery-password"
                                type={visible ? "text" : "password"}
                                autoComplete="new-password"
                                placeholder="Minimum 8 characters"
                                minLength={8}
                                maxLength={72}
                                value={password}
                                required
                                disabled={busy}
                                onChange={e => setPassword(e.target.value)}
                            />

                            <button
                                type="button"
                                className="ta-recovery-eye"
                                aria-label={visible ? "Hide passwords" : "Show passwords"}
                                onClick={() => setVisible(value => !value)}
                            >
                                {visible ? <EyeOff size={18} /> : <Eye size={18} />}
                            </button>
                        </div>

                        <label htmlFor="recovery-confirm">
                            Confirm new password
                        </label>

                        <div className="ta-recovery-input">
                            <KeyRound size={18} />

                            <input
                                id="recovery-confirm"
                                type={visible ? "text" : "password"}
                                autoComplete="new-password"
                                placeholder="Re-enter new password"
                                value={confirmation}
                                maxLength={72}
                                required
                                disabled={busy}
                                onChange={e => setConfirmation(e.target.value)}
                            />
                        </div>

                        <button
                            type="submit"
                            className="ta-recovery-primary"
                            disabled={busy || !resetToken}
                        >
                            {busy && <LoaderCircle size={18} className="ta-auth-spin" />}
                            Change password
                        </button>

                        <button
                            type="button"
                            className="ta-recovery-link"
                            onClick={startAgain}
                            disabled={busy}
                        >
                            Start again
                        </button>
                    </form>
                )}

                {phase === "success" && (
                    <button
                        type="button"
                        className="ta-recovery-primary"
                        onClick={closeDialog}
                    >
                        Back to sign in
                    </button>
                )}

                <div className="ta-recovery-footer">
                    <ShieldCheck size={15} />
                    Secure account recovery
                </div>
            </dialog>
        </>
    );
}