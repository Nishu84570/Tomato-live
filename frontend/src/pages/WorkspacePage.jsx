import {
    useEffect,
    useRef,
    useState,
} from "react";

import {
    Link,
    Navigate,
} from "react-router-dom";

import {
    UserRound,
    ShieldCheck,
    Wallet,
    Package,
    MapPin,
    Sparkles,
    Headphones,
    ArrowUpRight,
    RefreshCw,
    AlertCircle,
    Pencil,
    Camera,
    Upload,
    Trash2,
    X,
    Check,
    CheckCircle2,
    Trophy,
    LoaderCircle,
} from "lucide-react";

import { useAuth } from "../context/AuthContext";

import {
    ROLE_HOME_ROUTES,
} from "../components/layout/SiteLayout";

import { fetchWallet } from "../api/wallet";

import { formatCoins } from "../api/checkout";

import api, {
    getApiError,
} from "../api/client";

import "../styles/pages/WorkspacePage.css";
import "../styles/pages/WorkspacePremium.css";


// ==========================================
// CUSTOMER SERVICES
// ==========================================

const WORKSPACE_MODULES = [
    {
        icon: Package,
        title: "Order history",
        description: "View and manage your food orders.",
        to: "/orders",
        color: "purple",
    },
    {
        icon: MapPin,
        title: "Live delivery tracking",
        description: "Track your rider and estimated arrival.",
        to: "/tracking",
        color: "blue",
    },
    {
        icon: Wallet,
        title: "Tomato Wallet",
        description: "Manage your Tomato Coins and transactions.",
        to: "/wallet",
        color: "green",
    },
    {
        icon: Sparkles,
        title: "Earning Arena",
        description: "Complete daily challenges and earn coins.",
        to: "/arena",
        color: "gold",
    },
    {
        icon: Headphones,
        title: "Tomato AI Assistant",
        description: "Get help with orders, rewards and deliveries.",
        to: "/support",
        color: "purple",
    },
];


// ==========================================
// COMPRESS PROFILE PHOTO
// ==========================================

async function prepareProfilePhoto(file) {

    const allowedTypes = [
        "image/jpeg",
        "image/png",
        "image/webp",
    ];

    if (!allowedTypes.includes(file.type)) {

        throw new Error(
            "Please choose a JPG, PNG or WebP image."
        );
    }

    if (file.size > 5 * 1024 * 1024) {

        throw new Error(
            "Image must be smaller than 5 MB."
        );
    }

    const objectUrl =
        URL.createObjectURL(file);

    try {

        const image = new Image();

        await new Promise((resolve, reject) => {

            image.onload = resolve;

            image.onerror = () =>
                reject(
                    new Error("Unable to read this image.")
                );

            image.src = objectUrl;
        });

        const canvas =
            document.createElement("canvas");

        canvas.width = 256;

        canvas.height = 256;

        const context =
            canvas.getContext("2d");

        if (!context) {

            throw new Error(
                "Unable to process profile image."
            );
        }

        const size = Math.min(
            image.naturalWidth,
            image.naturalHeight
        );

        if (!size) {

            throw new Error(
                "Invalid image dimensions."
            );
        }

        const x =
            (image.naturalWidth - size) / 2;

        const y =
            (image.naturalHeight - size) / 2;

        context.fillStyle = "#ffffff";

        context.fillRect(0, 0, 256, 256);

        context.drawImage(

            image,

            x,
            y,
            size,
            size,

            0,
            0,
            256,
            256
        );

        let result =
            canvas.toDataURL(
                "image/jpeg",
                0.85
            );

        if (result.length > 170000) {

            result = canvas.toDataURL(
                "image/jpeg",
                0.65
            );
        }

        return result;

    } finally {

        URL.revokeObjectURL(objectUrl);
    }
}


// ==========================================
// PROFILE AVATAR
// ==========================================

function ProfileAvatar({
    photo,
    name,
    className = "",
}) {

    return (

        <div
            className={
                `ma-avatar ${className}`
            }
        >

            {photo ? (

                <img
                    src={photo}
                    alt={`${name || "Customer"} profile`}
                />

            ) : (

                <UserRound
                    size={42}
                    strokeWidth={1.7}
                />
            )}

        </div>
    );
}


// ==========================================
// INTERACTIVE KPI
// ==========================================

function WorkspaceKpi({

    icon: Icon,

    value,

    label,

    color,

    to,

}) {

    return (

        <Link

            to={to}

            className={
                `ma-kpi ma-ring ma-${color}`
            }
        >

            <span className="ma-kpi-arrow">
                <ArrowUpRight size={20} />
            </span>

            <div className="ma-kpi-icon">

                <Icon
                    size={31}
                    strokeWidth={1.8}
                />

            </div>

            <strong className="ma-kpi-value">

                {value}

            </strong>

            <span className="ma-kpi-label">

                {label}

            </span>

        </Link>
    );
}


// ==========================================
// SERVICE CARD
// ==========================================

function WorkspaceModule({

    icon: Icon,

    title,

    description,

    to,

    color,

}) {

    return (

        <Link

            to={to}

            className={
                `ma-service ma-${color}`
            }
        >

            <div className="ma-service-top">

                <div className="ma-service-icon">

                    <Icon
                        size={27}
                        strokeWidth={1.8}
                    />

                </div>

                <ArrowUpRight
                    className="ma-service-arrow"
                    size={21}
                />

            </div>

            <h3>{title}</h3>

            <p>{description}</p>

        </Link>
    );
}


// ==========================================
// EDIT PROFILE MODAL
// ==========================================

function EditProfileModal({

    profile,

    onClose,

    onSaved,

}) {

    const dialogRef = useRef(null);

    const fileInputRef = useRef(null);

    const uploadVersion = useRef(0);

    const savingRef = useRef(false);

    const [name, setName] = useState(
        profile.name || ""
    );

    const [photo, setPhoto] = useState(
        profile.profilePhoto || null
    );

    const [processing, setProcessing] =
        useState(false);

    const [saving, setSaving] =
        useState(false);

    const [error, setError] =
        useState("");


    // ======================================
    // NATIVE ACCESSIBLE MODAL
    // ======================================

    useEffect(() => {

        const dialog = dialogRef.current;

        if (dialog && !dialog.open) {
            dialog.showModal();
        }

        return () => {

            uploadVersion.current++;

            if (dialog?.open) {
                dialog.close();
            }
        };

    }, []);


    // ======================================
    // CHOOSE PROFILE IMAGE
    // ======================================

    async function handlePhoto(event) {

        const file = event.target.files?.[0];

        event.target.value = "";

        if (!file || savingRef.current) {
            return;
        }

        const version =
            ++uploadVersion.current;

        setProcessing(true);

        setError("");

        try {

            const result =
                await prepareProfilePhoto(file);

            if (
                version === uploadVersion.current
            ) {
                setPhoto(result);
            }

        } catch (exception) {

            if (
                version === uploadVersion.current
            ) {

                setError(
                    exception.message ||
                    "Unable to process image."
                );
            }

        } finally {

            if (
                version === uploadVersion.current
            ) {

                setProcessing(false);
            }
        }
    }


    // ======================================
    // REMOVE PHOTO
    // ======================================

    function removePhoto() {

        uploadVersion.current++;

        setPhoto(null);

        setProcessing(false);

        setError("");
    }


    function closeModal() {

        if (!savingRef.current) {

            uploadVersion.current++;

            onClose();
        }
    }


    // ======================================
    // SAVE PROFILE
    // ======================================

    async function saveProfile(event) {

        event.preventDefault();

        if (
            savingRef.current ||
            processing
        ) {
            return;
        }

        const cleanName = name.trim();

        if (
            !cleanName ||
            cleanName.length > 100
        ) {

            setError(
                "Please enter a valid name."
            );

            return;
        }

        savingRef.current = true;

        setSaving(true);

        setError("");

        try {

            const response = await api.put(

                "/wallet/account/profile",

                {
                    name: cleanName,

                    profilePhoto: photo,
                }
            );

            onSaved(response.data);

        } catch (exception) {

            setError(
                getApiError(exception) ||
                "Unable to update profile."
            );

        } finally {

            savingRef.current = false;

            setSaving(false);
        }
    }


    return (

        <dialog

            ref={dialogRef}

            className="ma-edit-dialog"

            aria-labelledby="ma-edit-title"

            onCancel={event => {

                event.preventDefault();

                closeModal();
            }}

            onClick={event => {

                if (
                    event.target ===
                    event.currentTarget
                ) {
                    closeModal();
                }
            }}
        >

            <form

                className="ma-edit-content"

                onSubmit={saveProfile}
            >

                <header className="ma-dialog-header">

                    <h2 id="ma-edit-title">
                        Edit profile
                    </h2>

                    <button

                        type="button"

                        className="ma-close-button"

                        aria-label="Close profile editor"

                        disabled={saving}

                        onClick={closeModal}
                    >
                        <X size={23} />
                    </button>

                </header>


                <div className="ma-edit-photo">

                    <div className="ma-photo-wrapper">

                        <ProfileAvatar

                            photo={photo}

                            name={name}

                            className="ma-edit-avatar"
                        />

                        <button

                            type="button"

                            className="ma-camera-button"

                            aria-label="Change profile photo"

                            disabled={processing || saving}

                            onClick={() =>
                                fileInputRef.current?.click()
                            }
                        >

                            <Camera size={19} />

                        </button>

                    </div>


                    <input

                        ref={fileInputRef}

                        type="file"

                        accept="image/jpeg,image/png,image/webp"

                        hidden

                        onChange={handlePhoto}
                    />


                    <div className="ma-photo-actions">

                        <button

                            type="button"

                            className="ma-secondary-button"

                            disabled={processing || saving}

                            onClick={() =>
                                fileInputRef.current?.click()
                            }
                        >

                            {processing ? (

                                <LoaderCircle

                                    size={17}

                                    className="ma-spin"
                                />

                            ) : (

                                <Upload size={17} />

                            )}

                            {processing

                                ? "Processing..."

                                : "Upload photo"}

                        </button>


                        {photo && (

                            <button

                                type="button"

                                className="ma-remove-photo"

                                disabled={saving}

                                onClick={removePhoto}
                            >

                                <Trash2 size={17} />

                                Remove

                            </button>
                        )}

                    </div>

                    <small>
                        JPG, PNG or WebP · Maximum 5 MB
                    </small>

                </div>


                <div className="ma-form-fields">

                    <label htmlFor="ma-profile-name">

                        Full name

                    </label>

                    <input

                        id="ma-profile-name"

                        type="text"

                        value={name}

                        maxLength={100}

                        required

                        disabled={saving}

                        autoComplete="name"

                        onChange={event =>
                            setName(event.target.value)
                        }
                    />


                    <label htmlFor="ma-profile-email">

                        Email address

                    </label>

                    <input

                        id="ma-profile-email"

                        type="email"

                        value={profile.email || ""}

                        readOnly

                        autoComplete="email"
                    />

                    <small>
                        Your registered email cannot be changed here.
                    </small>

                </div>


                {error && (

                    <div

                        className="ma-alert ma-error"

                        role="alert"
                    >

                        <AlertCircle size={19} />

                        <span>{error}</span>

                    </div>
                )}


                <footer className="ma-dialog-footer">

                    <button

                        type="button"

                        className="ma-secondary-button"

                        disabled={saving}

                        onClick={closeModal}
                    >

                        Cancel

                    </button>


                    <button

                        type="submit"

                        className="ma-save-button"

                        disabled={
                            processing ||
                            saving ||
                            !name.trim()
                        }
                    >

                        {saving ? (

                            <LoaderCircle

                                size={19}

                                className="ma-spin"
                            />

                        ) : (

                            <Check size={19} />

                        )}

                        {saving

                            ? "Saving..."

                            : "Save changes"}

                    </button>

                </footer>

            </form>

        </dialog>
    );
}


// ==========================================
// CUSTOMER ACCOUNT PAGE
// ==========================================

function CustomerWorkspace({ user }) {

    const {
        updateProfileName,
    } = useAuth();

    const [profile, setProfile] =
        useState(null);

    const [wallet, setWallet] =
        useState(null);

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");

    const [success, setSuccess] =
        useState("");

    const [editing, setEditing] =
        useState(false);

    const [refresh, setRefresh] =
        useState(0);


    // ======================================
    // LOAD CUSTOMERS DATA
    // ======================================

    useEffect(() => {

        const controller =
            new AbortController();

        async function loadAccount() {

            setLoading(true);

            setError("");

            const results =
                await Promise.allSettled([

                    api.get(

                        "/wallet/account",

                        {
                            signal: controller.signal,
                        }
                    ),

                    fetchWallet(
                        controller.signal
                    ),
                ]);

            if (controller.signal.aborted) {
                return;
            }

            const [
                accountResult,
                walletResult,
            ] = results;

            const errors = [];

            if (
                accountResult.status === "fulfilled"
            ) {

                const account =
                    accountResult.value.data;

                setProfile(account);

                updateProfileName(
                    account.id,
                    account.name
                );

            } else {

                errors.push(
                    getApiError(accountResult.reason)
                );
            }


            if (
                walletResult.status === "fulfilled"
            ) {

                setWallet(walletResult.value);

            } else {

                errors.push(
                    getApiError(walletResult.reason)
                );
            }


            setError(
                [...new Set(errors)]
                    .filter(Boolean)
                    .join(" ")
            );

            setLoading(false);
        }

        loadAccount();

        return () =>
            controller.abort();

    }, [
        user.id,
        refresh,
        updateProfileName,
    ]);


    // ======================================
    // AUTO HIDE SUCCESS MESSAGE
    // ======================================

    useEffect(() => {

        if (!success) {
            return;
        }

        const timer = setTimeout(
            () => setSuccess(""),
            3500
        );

        return () =>
            clearTimeout(timer);

    }, [success]);


    // ======================================
    // PROFILE SAVED
    // ======================================

    function handleProfileSaved(updated) {

        setProfile(updated);

        updateProfileName(
            updated.id,
            updated.name
        );

        setEditing(false);

        setSuccess(
            "Profile updated successfully."
        );
    }


    const displayName =
        profile?.name ||
        user.name ||
        "Tomato user";

    const firstName =
        displayName.trim().split(/\s+/)[0];

    const balance =
        wallet?.balance != null

            ? `${formatCoins(wallet.balance)} TC`

            : loading ? "..." : "—";

    const orders =
        profile?.totalOrders ??
        (loading ? "..." : "—");

    const challenges =
        profile?.completedChallenges != null

            ? `${profile.completedChallenges} / 3`

            : loading ? "..." : "—";


    return (

        <main className="ma-page">


            {/* PAGE HEADING */}

            <header className="ma-heading">

                <h1>My account</h1>

                <button

                    type="button"

                    className="ma-refresh"

                    disabled={loading || editing}

                    onClick={() =>
                        setRefresh(value => value + 1)
                    }
                >

                    <RefreshCw

                        size={17}

                        className={
                            loading ? "ma-spin" : ""
                        }
                    />

                    Refresh

                </button>

            </header>


            {/* PROFILE */}

            <section className="ma-profile">

                <div className="ma-profile-main">

                    <div className="ma-photo-wrapper">

                        <ProfileAvatar

                            photo={profile?.profilePhoto}

                            name={displayName}
                        />

                        <button

                            type="button"

                            className="ma-camera-button"

                            aria-label="Edit profile photo"

                            disabled={!profile || loading}

                            onClick={() =>
                                setEditing(true)
                            }
                        >

                            <Camera size={18} />

                        </button>

                    </div>


                    <div className="ma-profile-details">

                        <h2>Hi, {firstName}</h2>

                        <strong>

                            {displayName}

                        </strong>

                        <span>

                            {profile?.email || user.email}

                        </span>


                        <div className="ma-verified">

                            <ShieldCheck size={16} />

                            Authenticated customer

                        </div>

                    </div>

                </div>


                <button

                    type="button"

                    className="ma-edit-button"

                    disabled={!profile || loading}

                    onClick={() =>
                        setEditing(true)
                    }
                >

                    <Pencil size={17} />

                    Edit profile

                </button>

            </section>


            {/* INTERACTIVE KPIS */}

            <section

                className="ma-kpi-grid"

                aria-label="Account statistics"
            >

                <WorkspaceKpi

                    icon={Wallet}

                    value={balance}

                    label="Wallet balance"

                    color="green"

                    to="/wallet"
                />


                <WorkspaceKpi

                    icon={Package}

                    value={orders}

                    label="Total orders"

                    color="blue"

                    to="/orders"
                />


                <WorkspaceKpi

                    icon={Trophy}

                    value={challenges}

                    label="Today's challenges completed"

                    color="gold"

                    to="/arena"
                />

            </section>


            {/* ERROR MESSAGE */}

            {error && (

                <div

                    className="ma-alert ma-error"

                    role="alert"
                >

                    <AlertCircle size={20} />

                    <span>{error}</span>

                    <button

                        type="button"

                        disabled={loading}

                        onClick={() =>
                            setRefresh(value => value + 1)
                        }
                    >
                        Retry
                    </button>

                </div>
            )}


            {/* CUSTOMER SERVICES */}

            <div className="ma-section-heading">

                <h2>Your services</h2>

            </div>


            <section className="ma-service-grid">

                {WORKSPACE_MODULES.map(module => (

                    <WorkspaceModule

                        key={module.to}

                        {...module}
                    />

                ))}

            </section>


            {/* PROFILE EDITOR */}

            {editing && profile && (

                <EditProfileModal

                    profile={profile}

                    onClose={() =>
                        setEditing(false)
                    }

                    onSaved={handleProfileSaved}
                />
            )}


            {/* SUCCESS TOAST */}

            {success && (

                <div

                    className="ma-toast"

                    role="status"
                >

                    <CheckCircle2 size={22} />

                    <span>{success}</span>

                    <button

                        type="button"

                        aria-label="Dismiss notification"

                        onClick={() =>
                            setSuccess("")
                        }
                    >

                        <X size={18} />

                    </button>

                </div>
            )}

        </main>
    );
}


// ==========================================
// ROLE PROTECTION
// ==========================================

export default function WorkspacePage() {

    const { user } = useAuth();

    if (!user) {

        return null;
    }

    if (user.role !== "CUSTOMER") {

        return (

            <Navigate

                to={
                    ROLE_HOME_ROUTES[user.role] ||
                    "/"
                }

                replace
            />
        );
    }

    return (

        <CustomerWorkspace

            key={user.id}

            user={user}
        />
    );
}