
import PasswordRecovery from "../components/PasswordRecovery";
import {
    useRef,
    useState,
} from "react";

import {
    Link,
    Navigate,
} from "react-router-dom";

import {
    ArrowLeft,
    ArrowRight,
    ChefHat,
    Eye,
    EyeOff,
    LoaderCircle,
    LockKeyhole,
    Mail,
    UserRound,
    ShieldCheck,
    CircleAlert,
    CircleCheck,
    Circle,
    Bike,
    Wallet,
    Utensils,
} from "lucide-react";

import {
    useAuth,
} from "../context/AuthContext";

import {
    getApiError,
} from "../api/client";

import "../styles/pages/AuthPage.css";


// ==========================================
// ROLE BASED REDIRECTION
// ==========================================

const ROLE_ROUTES = {

    CUSTOMER: "/",

    ADMIN: "/admin",

    RESTAURANT: "/restaurant",

    RIDER: "/rider",

};


// ==========================================
// INITIAL FORM
// ==========================================

const INITIAL_FORM = {

    name: "",

    email: "",

    password: "",

    confirmPassword: "",

};


// ==========================================
// PASSWORD REQUIREMENT
// ==========================================

function PasswordRequirement({
    satisfied,
    children,
}) {

    return (

        <div
            className={
                "ta-password-requirement" +
                (
                    satisfied
                        ? " satisfied"
                        : ""
                )
            }
        >

            {satisfied ? (

                <CircleCheck size={15} />

            ) : (

                <Circle size={14} />

            )}

            <span>
                {children}
            </span>

        </div>

    );
}


// ==========================================
// AUTHENTICATION VISUAL
// ==========================================

function AuthVisual() {

    const [imageFailed, setImageFailed] =
        useState(false);

    return (

        <aside className="ta-auth-visual">

            {!imageFailed && (

                <img
                    className="ta-auth-food-image"
                    src={
                        `${import.meta.env.BASE_URL}food/margherita.jpg`
                    }
                    alt="Freshly prepared Margherita pizza"
                    onError={() =>
                        setImageFailed(true)
                    }
                />

            )}

            <div className="ta-auth-visual-overlay" />

            <div className="ta-auth-visual-content">

                <div className="ta-visual-features">

                    <div>

                        <Utensils size={19} />

                        Order food

                    </div>

                    <div>

                        <Bike size={20} />

                        Track delivery

                    </div>

                    <div>

                        <Wallet size={19} />

                        Earn coins

                    </div>

                </div>

            </div>

        </aside>

    );
}


// ==========================================
// AUTHENTICATION FORM
// ==========================================

function AuthForm({
    isRegister,
    login,
    register,
    sessionMessage,
}) {

    const [form, setForm] =
        useState(INITIAL_FORM);

    const [showPassword, setShowPassword] =
        useState(false);

    const [
        showConfirmPassword,
        setShowConfirmPassword,
    ] = useState(false);

    const [submitting, setSubmitting] =
        useState(false);

    const [error, setError] =
        useState("");

    const requestRef = useRef(false);




    // ======================================
    // LIVE PASSWORD VALIDATION
    // ======================================

    const passwordBytes =
        new TextEncoder()
            .encode(form.password)
            .length;

    const validLength =
        form.password.length >= 8;

    const validByteLength =
        passwordBytes <= 72;

    const passwordsMatch =
        Boolean(form.confirmPassword) &&
        form.password === form.confirmPassword;


    // ======================================
    // UPDATE INPUT FIELD
    // ======================================

    function updateField(event) {

        const {
            name,
            value,
        } = event.target;

        setForm(previous => ({

            ...previous,

            [name]: value,

        }));

        setError("");
    }


    // ======================================
    // FORM VALIDATION
    // ======================================

    function validateForm() {

        if (
            isRegister &&
            !form.name.trim()
        ) {

            return "Please enter your full name.";

        }

        if (
            isRegister &&
            form.name.trim().length > 100
        ) {

            return "Name cannot exceed 100 characters.";

        }

        if (!form.email.trim()) {

            return "Please enter your email address.";

        }

        if (!form.password) {

            return "Please enter your password.";

        }

        if (
            isRegister &&
            !validLength
        ) {

            return "Password must contain at least 8 characters.";

        }

        if (!validByteLength) {

            return "Password cannot exceed 72 bytes.";

        }

        if (
            isRegister &&
            !passwordsMatch
        ) {

            return "Passwords do not match.";

        }

        return "";
    }


    // ======================================
    // LOGIN / REGISTER
    // ======================================

    async function handleSubmit(event) {

        const selectedWorld = "VIRTUAL";

        event?.preventDefault();

        if (requestRef.current) {
            return;
        }

        const validationError =
            validateForm();

        if (validationError) {

            setError(validationError);

            return;
        }



        requestRef.current = true;

        setSubmitting(true);

        setError("");

        try {

            if (isRegister) {

                await register(
                    form.name.trim(),
                    form.email.trim(),
                    form.password,
                    selectedWorld ?? "VIRTUAL"
                );

            } else {

                await login(

                    form.email.trim(),

                    form.password

                );
            }

            // AuthContext updates the authenticated
            // user, and AuthPage redirects according
            // to the verified account role.

        } catch (exception) {

            setError(
                getApiError(exception) ||
                "Authentication failed."
            );

        } finally {

            requestRef.current = false;

            setSubmitting(false);
        }
    }


    function preventNavigationWhileSubmitting(
        event
    ) {

        if (submitting) {
            event.preventDefault();
        }
    }


    // ======================================
    // AUTH FORM UI
    // ======================================

    return (

        <section className="ta-auth-card">


            <header className="ta-auth-heading">

                <Link
                    to="/"
                    className="ta-auth-logo"
                    onClick={
                        preventNavigationWhileSubmitting
                    }
                >

                    <span className="ta-auth-logo-icon">

                        <ChefHat
                            size={29}
                            strokeWidth={1.9}
                        />

                    </span>

                    <span>

                        Tomato <span>AI</span>

                    </span>

                </Link>

                <h1 className="ta-auth-gradient-heading">

                    {isRegister
                        ? "Create your account"
                        : "Welcome back"
                    }

                </h1>

                <p>

                    {isRegister
                        ? "Join Tomato Live and start ordering."
                        : "Sign in to continue to Tomato Live."
                    }

                </p>

            </header>


            {/* LOGIN / REGISTER TABS */}

            <nav
                className="ta-auth-tabs"
                aria-label="Authentication"
            >

                <Link
                    to="/login"
                    className={
                        !isRegister
                            ? "active"
                            : ""
                    }
                    aria-current={
                        !isRegister
                            ? "page"
                            : undefined
                    }
                    onClick={
                        preventNavigationWhileSubmitting
                    }
                >

                    Sign in

                </Link>

                <Link
                    to="/register"
                    className={
                        isRegister
                            ? "active"
                            : ""
                    }
                    aria-current={
                        isRegister
                            ? "page"
                            : undefined
                    }
                    onClick={
                        preventNavigationWhileSubmitting
                    }
                >

                    Register

                </Link>

            </nav>


            {/* ERROR MESSAGE */}

            {error && (

                <div
                    className="ta-auth-error"
                    role="alert"
                >

                    <CircleAlert size={19} />

                    <span>
                        {error}
                    </span>

                </div>

            )}


            {/* SESSION MESSAGE */}

            {!error && sessionMessage && (

                <div
                    className="ta-auth-notice"
                    role="status"
                >

                    {sessionMessage}

                </div>

            )}


            {/* FORM */}

            <form
                className="ta-auth-form"
                onSubmit={handleSubmit}
            >

                {/* FULL NAME */}

                {isRegister && (

                    <div className="ta-auth-field">

                        <label htmlFor="auth-name">

                            Full name

                        </label>

                        <div className="ta-auth-input">

                            <UserRound size={19} />

                            <input
                                id="auth-name"
                                name="name"
                                type="text"
                                placeholder="Enter your full name"
                                autoComplete="name"
                                maxLength={100}
                                value={form.name}
                                onChange={updateField}
                                disabled={submitting}
                                required
                            />

                        </div>

                    </div>

                )}


                {/* EMAIL */}

                <div className="ta-auth-field">

                    <label htmlFor="auth-email">

                        Email address

                    </label>

                    <div className="ta-auth-input">

                        <Mail size={19} />

                        <input
                            id="auth-email"
                            name="email"
                            type="email"
                            placeholder="you@example.com"
                            autoComplete="email"
                            maxLength={254}
                            value={form.email}
                            onChange={updateField}
                            disabled={submitting}
                            required
                        />

                    </div>

                </div>


                {/* PASSWORD */}

                <div className="ta-auth-field">

                    <label htmlFor="auth-password">

                        Password

                    </label>

                    <div className="ta-auth-input">

                        <LockKeyhole size={19} />

                        <input
                            id="auth-password"
                            name="password"
                            type={
                                showPassword
                                    ? "text"
                                    : "password"
                            }
                            placeholder={
                                isRegister
                                    ? "Create a password"
                                    : "Enter your password"
                            }
                            autoComplete={
                                isRegister
                                    ? "new-password"
                                    : "current-password"
                            }
                            minLength={
                                isRegister
                                    ? 8
                                    : undefined
                            }
                            maxLength={72}
                            value={form.password}
                            onChange={updateField}
                            disabled={submitting}
                            required
                        />

                        <button
                            type="button"
                            className="ta-auth-password-toggle"
                            aria-label={
                                showPassword
                                    ? "Hide password"
                                    : "Show password"
                            }
                            aria-pressed={showPassword}
                            onClick={() =>
                                setShowPassword(
                                    previous => !previous
                                )
                            }
                        >

                            {showPassword ? (

                                <EyeOff size={19} />

                            ) : (

                                <Eye size={19} />

                            )}

                        </button>

                    </div>

                </div>


                {/* CONFIRM PASSWORD */}

                {isRegister && (

                    <>

                        <div className="ta-auth-field">

                            <label htmlFor="auth-confirm">

                                Confirm password

                            </label>

                            <div
                                className={
                                    "ta-auth-input" +
                                    (
                                        passwordsMatch
                                            ? " ta-input-valid"
                                            : ""
                                    )
                                }
                            >

                                <LockKeyhole size={19} />

                                <input
                                    id="auth-confirm"
                                    name="confirmPassword"
                                    type={
                                        showConfirmPassword
                                            ? "text"
                                            : "password"
                                    }
                                    placeholder="Re-enter your password"
                                    autoComplete="new-password"
                                    maxLength={72}
                                    value={form.confirmPassword}
                                    onChange={updateField}
                                    disabled={submitting}
                                    required
                                />

                                <button
                                    type="button"
                                    className="ta-auth-password-toggle"
                                    aria-label={
                                        showConfirmPassword
                                            ? "Hide confirmation password"
                                            : "Show confirmation password"
                                    }
                                    aria-pressed={
                                        showConfirmPassword
                                    }
                                    onClick={() =>
                                        setShowConfirmPassword(
                                            previous => !previous
                                        )
                                    }
                                >

                                    {showConfirmPassword ? (

                                        <EyeOff size={19} />

                                    ) : (

                                        <Eye size={19} />

                                    )}

                                </button>

                            </div>

                        </div>


                        {/* PASSWORD REQUIREMENTS */}

                        <div className="ta-password-checklist">

                            <PasswordRequirement
                                satisfied={validLength}
                            >

                                Minimum 8 characters

                            </PasswordRequirement>

                            <PasswordRequirement
                                satisfied={passwordsMatch}
                            >

                                Passwords match

                            </PasswordRequirement>

                            {!validByteLength && (

                                <PasswordRequirement
                                    satisfied={false}
                                >

                                    Maximum 72 bytes

                                </PasswordRequirement>

                            )}

                        </div>

                    </>

                )}


                {/* SUBMIT */}

                <button
                    type="submit"
                    className="ta-auth-submit"
                    disabled={submitting}
                >

                    {submitting ? (

                        <>

                            <LoaderCircle
                                size={20}
                                className="ta-auth-spin"
                            />

                            {isRegister
                                ? "Creating account..."
                                : "Signing in..."
                            }

                        </>

                    ) : (

                        <>

                            {isRegister
                                ? "Create account"
                                : "Sign in"
                            }

                            <ArrowRight size={20} />

                        </>

                    )}

                </button>

            </form>

            {!isRegister && (
                <PasswordRecovery
                    initialEmail={form.email}
                    disabled={submitting}
                    onReset={() => {
                        setForm(previous => ({
                            ...previous,
                            password: "",
                            confirmPassword: ""
                        }));

                        setError("");
                    }}
                />
            )}


            {/* SWITCH ACCOUNT MODE */}

            <div className="ta-auth-switch">

                {isRegister
                    ? "Already have an account?"
                    : "New to Tomato Live?"
                }

                {" "}

                <Link
                    to={
                        isRegister
                            ? "/login"
                            : "/register"
                    }
                    onClick={
                        preventNavigationWhileSubmitting
                    }
                >

                    {isRegister
                        ? "Sign in"
                        : "Create an account"
                    }

                </Link>

            </div>


            <div className="ta-auth-security">

                <ShieldCheck size={17} />

                Secure account access

            </div>

        </section>

    );
}


// ==========================================
// MAIN AUTH PAGE
// ==========================================

export default function AuthPage({
    mode = "login",
}) {

    const {
        user,
        loading,
        login,
        register,
        sessionMessage,
    } = useAuth();

    const isRegister =
        mode === "register";


    // ======================================
    // RESTORE EXISTING SESSION
    // ======================================

    if (loading) {

        return (

            <main className="ta-auth-page">

                <div
                    className="ta-auth-session-loading"
                    role="status"
                >

                    <LoaderCircle
                        size={38}
                        className="ta-auth-spin"
                    />

                    <span>
                        Restoring your session...
                    </span>

                </div>

            </main>

        );
    }


    // ======================================
    // ROLE BASED REDIRECTION
    // ======================================

    if (user) {

        return (

            <Navigate
                to={
                    ROLE_ROUTES[user.role] || "/"
                }
                replace
            />

        );
    }


    // ======================================
    // AUTH PAGE LAYOUT
    // ======================================

    return (

        <main className="ta-auth-page">

            <div className="ta-auth-background-glow" />

            <header className="ta-auth-topbar">

                <Link
                    to="/"
                    className="ta-auth-back"
                >

                    <ArrowLeft size={18} />

                    Back to home

                </Link>

            </header>


            <div className="ta-auth-shell">

                <AuthVisual />

                <AuthForm
                    key={mode}
                    isRegister={isRegister}
                    login={login}
                    register={register}
                    sessionMessage={sessionMessage}
                />

            </div>


            <footer className="ta-auth-footer">

                Â© {new Date().getFullYear()} Tomato AI

            </footer>

        </main>

    );
}
