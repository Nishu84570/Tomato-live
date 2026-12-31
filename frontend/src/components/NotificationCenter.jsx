import {

    useCallback,

    useEffect,

    useId,

    useRef,

    useState,

} from "react";


import {

    Bell,

    BellRing,

    X,

    CheckCheck,

    RefreshCw,

    LoaderCircle,

    Inbox,

    AlertCircle,

    ChevronLeft,

    ChevronRight,

    Wifi,

    WifiOff,

    Volume2,

    VolumeX,

    UserRound,

    ShoppingBag,

    MapPin,

    CircleCheck,

    Gift,

    Trophy,

    Sparkles,

    Check,

    Trash2,

    ArrowUpRight,

    AudioLines,

    Play,

} from "lucide-react";


import { Link } from "react-router-dom";


import {

    getApiError,

    readSession,

} from "../api/client";


import {

    getNotifications,

    markNotificationAsRead,

    markAllNotificationsAsRead,

    deleteNotification,

    connectNotificationStream,

    formatNotificationTime,

} from "../api/notifications";


import useNotificationVoice, {

    VOICE_PROFILES,

    isSupportedNotification,

} from "../utils/useNotificationVoice";


import "../styles/components/NotificationCenter.css";

import "../styles/components/NotificationCard.css";


const PAGE_SIZE = 15;

const POLLING_INTERVAL = 5000;


const EVENT_CONFIG = {

    PASSWORD_CHANGED: {
        icon: UserRound,
        color: "green",
        category: "Account security",
    },

    ACCOUNT_SIGNED_IN: {

        icon: UserRound,

        color: "purple",

        category: "Account",

    },

    PAYMENT_SUCCEEDED: {

        icon: ShoppingBag,

        color: "orange",

        category: "Order confirmed",

        title: "Order placed successfully",

    },

    ORDER_ARRIVED: {

        icon: MapPin,

        color: "red",

        category: "Receive your order",

        title: "Your order has arrived!",

    },

    ORDER_DELIVERED: {

        icon: CircleCheck,

        color: "green",

        category: "Delivery completed",

        title: "Order received successfully",

    },

    DAILY_CHECK_IN_REWARD: {

        icon: Gift,

        color: "blue",

        category: "Daily reward",

        title: "Daily coins claimed",

    },

    WEEKLY_REWARD_CREDITED: {

        icon: Trophy,

        color: "gold",

        category: "Weekly reward",

        title: "Weekly coins claimed",

    },

    QUIZ_REWARD: {

        icon: Sparkles,

        color: "purple",

        category: "Challenge completed",

    },

};


// ==========================================
// PREMIUM VOICE SETTINGS
// ==========================================

function VoiceSettings({

    voice,

    unreadCount,

}) {

    const activeProfile =

        VOICE_PROFILES.find(

            item => item.id === voice.selectedVoice

        ) || VOICE_PROFILES[0];


    const systemVoice =

        voice.availableVoices.length

            ? voice.availableVoices[

                activeProfile.voiceIndex

                %

                voice.availableVoices.length

            ]

            : null;


    return (

        <div

            style={{

                margin: "0 16px 14px",

                padding: "16px",

                borderRadius: "16px",

                border:

                    "1px solid rgba(139,92,246,0.24)",

                background:

                    "linear-gradient(120deg, rgba(139,92,246,0.10), rgba(16,185,129,0.05))",

            }}

        >

            <div

                style={{

                    display: "flex",

                    alignItems: "center",

                    justifyContent: "space-between",

                    gap: "12px",

                    flexWrap: "wrap",

                }}

            >

                <div>

                    <div

                        style={{

                            color: "var(--nc-purple)",

                            fontSize: "25px",

                            fontWeight: 800,

                        }}

                    >

                        {unreadCount}

                    </div>


                    <strong

                        style={{

                            color: "var(--nc-text)",

                            fontSize: "12px",

                        }}

                    >

                        Unread notifications

                    </strong>

                </div>


                <button

                    type="button"

                    disabled={!voice.supported}

                    onClick={voice.toggleVoice}

                    aria-pressed={voice.enabled}

                    style={{

                        display: "flex",

                        alignItems: "center",

                        gap: "8px",

                        padding: "10px 13px",

                        borderRadius: "11px",

                        background:

                            voice.enabled && voice.supported

                                ? "rgba(16,185,129,0.10)"

                                : "rgba(244,63,94,0.10)",

                        border:

                            voice.enabled && voice.supported

                                ? "1px solid rgba(16,185,129,0.24)"

                                : "1px solid rgba(244,63,94,0.24)",

                        color:

                            voice.enabled && voice.supported

                                ? "var(--nc-green)"

                                : "var(--nc-red)",

                        fontSize: "12px",

                        fontWeight: 700,

                        cursor: "pointer",

                    }}

                >

                    {voice.enabled && voice.supported

                        ? <Volume2 size={17} />

                        : <VolumeX size={17} />

                    }


                    {!voice.supported

                        ? "Voice unavailable"

                        : voice.enabled

                            ? "Voice ON"

                            : "Voice OFF"

                    }

                </button>

            </div>


            <div

                style={{

                    marginTop: "14px",

                    paddingTop: "13px",

                    borderTop:

                        "1px solid var(--nc-border)",

                }}

            >

                <label

                    htmlFor="tomato-voice-profile"

                    style={{

                        display: "flex",

                        alignItems: "center",

                        gap: "7px",

                        marginBottom: "9px",

                        fontSize: "12px",

                        fontWeight: 750,

                        color: "var(--nc-purple)",

                    }}

                >

                    <AudioLines size={17} />

                    Voice assistant

                </label>


                <div

                    style={{

                        display: "flex",

                        alignItems: "center",

                        gap: "8px",

                    }}

                >

                    <select

                        id="tomato-voice-profile"

                        value={voice.selectedVoice}

                        onChange={event =>

                            voice.changeVoice(

                                event.target.value
                            )
                        }

                        disabled={!voice.supported}

                        style={{

                            flex: 1,

                            minWidth: 0,

                            padding: "10px 12px",

                            borderRadius: "10px",

                            border:

                                "1px solid var(--nc-border)",

                            background:

                                "var(--nc-secondary)",

                            color:

                                "var(--nc-text)",

                            fontSize: "12px",

                            fontWeight: 650,

                            cursor: "pointer",

                        }}

                    >

                        {VOICE_PROFILES.map(profile => (

                            <option

                                key={profile.id}

                                value={profile.id}

                            >

                                {profile.name}

                                {" — "}

                                {profile.description}

                            </option>

                        ))}

                    </select>


                    <button

                        type="button"

                        title="Preview selected voice"

                        aria-label="Preview selected voice"

                        disabled={

                            !voice.supported

                            ||

                            !voice.enabled

                        }

                        onClick={voice.previewVoice}

                        style={{

                            display: "flex",

                            alignItems: "center",

                            gap: "6px",

                            padding: "10px 12px",

                            borderRadius: "10px",

                            border:

                                "1px solid rgba(139,92,246,0.25)",

                            background:

                                "rgba(139,92,246,0.10)",

                            color:

                                "var(--nc-purple)",

                            fontSize: "12px",

                            fontWeight: 700,

                            cursor: "pointer",

                        }}

                    >

                        <Play size={14} />

                        Preview

                    </button>

                </div>


                <div

                    style={{

                        marginTop: "8px",

                        color: "var(--nc-muted)",

                        fontSize: "10px",

                    }}

                >

                    {systemVoice

                        ? `Voice engine: ${systemVoice.name}`

                        : "Uses your browser's available voice"

                    }

                </div>

            </div>

        </div>

    );
}


// ==========================================
// NOTIFICATION CARD
// ==========================================

function SmartNotificationCard({

    notification,

    onRead,

    onDelete,

    onNavigate,

    disabled,

}) {

    const [confirmDelete, setConfirmDelete] =
        useState(false);


    const config =
        EVENT_CONFIG[notification.type];


    if (!config) {

        return null;
    }


    const Icon = config.icon;


    const urgent =

        notification.type === "ORDER_ARRIVED"

        && !notification.read;


    function handleRead() {

        if (!notification.read && !disabled) {

            onRead(notification.id);
        }
    }


    async function handleDelete() {

        const success =

            await onDelete(notification.id);


        if (!success) {

            setConfirmDelete(false);
        }
    }


    return (

        <article

            className={`notification-card ${

                notification.read

                    ? "notification-card-read"

                    : "notification-card-unread"

            }`}

            style={urgent ? {

                borderLeft: "3px solid #fb7185",

            } : undefined}

            onClick={event => {

                if (!event.target.closest("button, a")) {

                    handleRead();
                }
            }}

        >

            <div

                className={`notification-card-icon notification-color-${config.color}`}

            >

                <Icon size={22} strokeWidth={1.8} />

            </div>


            <div className="notification-card-body">

                <div className="notification-card-category">

                    <span>{config.category}</span>


                    {!notification.read && (

                        <span

                            className="notification-unread-dot"

                            aria-label="Unread"

                        />

                    )}

                </div>


                <h3>

                    {config.title || notification.title}

                </h3>


                <p>

                    {notification.message}

                </p>


                <time dateTime={notification.createdAt}>

                    {formatNotificationTime(

                        notification.createdAt
                    )}

                </time>


                {notification.orderId && (

                    <Link

                        to={`/orders/${notification.orderId}/track`}

                        className="notification-order-link"

                        onClick={() => {

                            handleRead();

                            onNavigate?.();
                        }}

                    >

                        {notification.type === "ORDER_ARRIVED"

                            ? "Receive order"

                            : "View order"

                        }

                        <ArrowUpRight size={14} />

                    </Link>

                )}


                {confirmDelete && (

                    <div className="notification-delete-confirm">

                        <p>

                            Delete this notification?

                        </p>


                        <div>

                            <button

                                type="button"

                                className="notification-confirm-cancel"

                                disabled={disabled}

                                onClick={() =>

                                    setConfirmDelete(false)
                                }

                            >

                                Cancel

                            </button>


                            <button

                                type="button"

                                className="notification-confirm-delete"

                                disabled={disabled}

                                onClick={handleDelete}

                            >

                                Delete

                            </button>

                        </div>

                    </div>

                )}

            </div>


            <div className="notification-card-actions">

                {!notification.read && (

                    <button

                        type="button"

                        title="Mark as read"

                        aria-label="Mark as read"

                        disabled={disabled}

                        onClick={handleRead}

                    >

                        <Check size={17} />

                    </button>

                )}


                <button

                    type="button"

                    title="Delete notification"

                    aria-label="Delete notification"

                    disabled={disabled}

                    onClick={() =>

                        setConfirmDelete(previous =>

                            !previous
                        )
                    }

                >

                    <Trash2 size={16} />

                </button>

            </div>

        </article>

    );
}


// ==========================================
// EMPTY STATE
// ==========================================

function NotificationEmpty({ unreadOnly }) {

    return (

        <div className="notification-empty">

            <div className="notification-empty-icon">

                {unreadOnly

                    ? <CheckCheck size={35} />

                    : <Inbox size={35} />

                }

            </div>


            <h3>

                {unreadOnly

                    ? "You're all caught up!"

                    : "No notifications yet"

                }

            </h3>


            <p>

                {unreadOnly

                    ? "You have no unread notifications."

                    : "Your important updates will appear here."

                }

            </p>

        </div>

    );
}


// ==========================================
// CONNECTION STATUS
// ==========================================

function ConnectionStatus({ status }) {

    const connected =
        status === "connected";


    const labels = {

        connected: "Live updates",

        connecting: "Connecting",

        reconnecting: "Reconnecting",

        offline: "Periodic updates",

    };


    return (

        <span

            className={`notification-connection ${

                connected

                    ? "notification-connected"

                    : ""

            }`}

            role="status"

        >

            {connected

                ? <Wifi size={13} />

                : <WifiOff size={13} />

            }


            {labels[status] || labels.offline}

        </span>

    );
}


// ==========================================
// MAIN NOTIFICATION CENTER
// ==========================================

export default function NotificationCenter() {

    const titleId = useId();

    const dialogId = useId();


    const userId =

        readSession()?.id || "anonymous";


    const voice =

        useNotificationVoice(userId);


    const {

        observeNotifications,

        unlockVoice,

    } = voice;


    const [open, setOpen] =
        useState(false);


    const [unreadCount, setUnreadCount] =
        useState(0);


    const [notifications, setNotifications] =
        useState([]);


    const [unreadOnly, setUnreadOnly] =
        useState(false);


    const [page, setPage] =
        useState(0);


    const [totalPages, setTotalPages] =
        useState(0);


    const [loading, setLoading] =
        useState(false);


    const [error, setError] =
        useState("");


    const [actionError, setActionError] =
        useState("");


    const [busy, setBusy] =
        useState(false);


    const [revision, setRevision] =
        useState(0);


    const [connectionStatus, setConnectionStatus] =
        useState("connecting");


    const dialogRef = useRef(null);

    const triggerRef = useRef(null);

    const actionRef = useRef(null);

    const busyRef = useRef(false);

    const mountedRef = useRef(false);

    const timerRef = useRef(null);


    // ==========================================
    // REFRESH
    // ==========================================

    const refreshNotifications = useCallback(() => {

        if (mountedRef.current) {

            setRevision(previous => previous + 1);
        }

    }, []);


    // ==========================================
    // REALTIME CONNECTION
    // ==========================================

    useEffect(() => {

        mountedRef.current = true;


        const controller =
            new AbortController();


        function scheduleRefresh() {

            if (timerRef.current) {

                return;
            }


            timerRef.current = setTimeout(() => {

                timerRef.current = null;

                refreshNotifications();

            }, 200);
        }


        connectNotificationStream({

            signal: controller.signal,

            onStatus: status => {

                if (!controller.signal.aborted) {

                    setConnectionStatus(status);
                }
            },

            onEvent: scheduleRefresh,

        }).catch(() => {

            if (!controller.signal.aborted) {

                setConnectionStatus("offline");
            }
        });


        const pollingTimer = setInterval(

            () => {

                if (!document.hidden) {

                    refreshNotifications();
                }

            },

            POLLING_INTERVAL
        );


        function handleVisibility() {

            if (!document.hidden) {

                refreshNotifications();
            }
        }


        document.addEventListener(

            "visibilitychange",

            handleVisibility
        );


        return () => {

            mountedRef.current = false;

            controller.abort();

            actionRef.current?.abort();

            clearInterval(pollingTimer);

            clearTimeout(timerRef.current);

            timerRef.current = null;


            document.removeEventListener(

                "visibilitychange",

                handleVisibility
            );
        };

    }, [refreshNotifications]);


    // ==========================================
    // UNREAD COUNT AND VOICE
    // ==========================================

    useEffect(() => {

        const controller =
            new AbortController();


        async function loadRecentNotifications() {

            try {

                const result = await getNotifications(

                    0,

                    100,

                    false,

                    controller.signal
                );


                if (controller.signal.aborted) {

                    return;
                }


                setUnreadCount(result.unreadCount);


                observeNotifications(

                    result.notifications
                );

            } catch {

                // Keep previous successful count.
            }
        }


        loadRecentNotifications();


        return () => controller.abort();

    }, [revision, observeNotifications]);


    // ==========================================
    // LOAD NOTIFICATION PAGE
    // ==========================================

    useEffect(() => {

        if (!open) {

            return;
        }


        const controller =
            new AbortController();


        async function loadPage() {

            try {

                setError("");


                const result = await getNotifications(

                    page,

                    PAGE_SIZE,

                    unreadOnly,

                    controller.signal
                );


                if (controller.signal.aborted) {

                    return;
                }


                const lastPage =

                    Math.max(

                        0,

                        result.totalPages - 1
                    );


                if (page > lastPage) {

                    setPage(lastPage);

                    return;
                }


                setNotifications(

                    result.notifications.filter(

                        notification =>
                            notification.type === "PASSWORD_CHANGED" ||
                            isSupportedNotification(notification)
                    )
                );


                setTotalPages(result.totalPages);

                setUnreadCount(result.unreadCount);

            } catch (exception) {

                if (!controller.signal.aborted) {

                    setError(

                        getApiError(exception)

                        || "Unable to load notifications."
                    );
                }

            } finally {

                if (!controller.signal.aborted) {

                    setLoading(false);
                }
            }
        }


        loadPage();


        return () => controller.abort();

    }, [

        open,

        page,

        unreadOnly,

        revision,

    ]);


    // ==========================================
    // NATIVE DIALOG
    // ==========================================

    useEffect(() => {

        const dialog =
            dialogRef.current;


        if (!open || !dialog) {

            return;
        }


        if (!dialog.open) {

            dialog.showModal();
        }


        return () => {

            if (dialog.open) {

                dialog.close();
            }
        };

    }, [open]);


    function openPopup() {

        unlockVoice();

        setPage(0);

        setError("");

        setActionError("");

        setLoading(true);

        setOpen(true);

        refreshNotifications();
    }


    function closePopup() {

        setOpen(false);

        triggerRef.current?.focus();
    }


    function changeFilter(next) {

        if (next === unreadOnly) {

            return;
        }


        setUnreadOnly(next);

        setPage(0);

        setNotifications([]);

        setLoading(true);
    }


    function changePage(next) {

        setPage(next);

        setNotifications([]);

        setLoading(true);
    }


    // ==========================================
    // NOTIFICATION ACTIONS
    // ==========================================

    async function runAction(action) {

        if (busyRef.current) {

            return false;
        }


        busyRef.current = true;

        setBusy(true);

        setActionError("");


        const controller =
            new AbortController();


        actionRef.current = controller;


        try {

            await action(controller.signal);


            if (!controller.signal.aborted) {

                refreshNotifications();

                return true;
            }


            return false;

        } catch (exception) {

            if (!controller.signal.aborted) {

                setActionError(

                    getApiError(exception)

                    || "Unable to update notification."
                );
            }


            return false;

        } finally {

            busyRef.current = false;


            if (mountedRef.current) {

                setBusy(false);
            }
        }
    }


    function handleRead(id) {

        return runAction(signal =>

            markNotificationAsRead(

                id,

                signal
            )
        );
    }


    function handleDelete(id) {

        return runAction(signal =>

            deleteNotification(

                id,

                signal
            )
        );
    }


    function handleReadAll() {

        return runAction(signal =>

            markAllNotificationsAsRead(signal)
        );
    }


    return (

        <div className="notification-center">

            <button

                ref={triggerRef}

                type="button"

                className={`notification-trigger ${

                    unreadCount > 0

                        ? "notification-has-unread"

                        : ""

                }`}

                aria-label={`Notifications, ${unreadCount} unread`}

                aria-haspopup="dialog"

                aria-expanded={open}

                aria-controls={dialogId}

                onClick={openPopup}

            >

                {unreadCount > 0

                    ? <BellRing size={21} />

                    : <Bell size={21} />

                }


                {unreadCount > 0 && (

                    <span className="notification-badge">

                        {unreadCount > 99

                            ? "99+"

                            : unreadCount

                        }

                    </span>

                )}

            </button>


            <dialog

                ref={dialogRef}

                id={dialogId}

                className="notification-drawer notification-premium-modal"

                aria-labelledby={titleId}

                onCancel={event => {

                    event.preventDefault();

                    closePopup();
                }}

                onClick={event => {

                    if (event.target !== dialogRef.current) {

                        return;
                    }


                    const bounds =

                        dialogRef.current.getBoundingClientRect();


                    if (

                        event.clientX < bounds.left

                        ||

                        event.clientX > bounds.right

                        ||

                        event.clientY < bounds.top

                        ||

                        event.clientY > bounds.bottom

                    ) {

                        closePopup();
                    }
                }}

            >

                {open && (

                    <div className="notification-drawer-content">

                        <header className="notification-drawer-header">

                            <div className="notification-heading">

                                <div className="notification-heading-icon">

                                    <BellRing size={24} />

                                </div>


                                <div>

                                    <h2 id={titleId}>

                                        Notifications

                                    </h2>


                                    <ConnectionStatus

                                        status={connectionStatus}

                                    />

                                </div>

                            </div>


                            <div className="notification-header-actions">

                                <button

                                    type="button"

                                    className="notification-sound-button"

                                    disabled={!voice.supported}

                                    aria-pressed={voice.enabled}

                                    aria-label="Toggle voice notifications"

                                    onClick={voice.toggleVoice}

                                    style={{

                                        color:

                                            voice.enabled && voice.supported

                                                ? "var(--nc-green)"

                                                : "var(--nc-red)",

                                    }}

                                >

                                    {voice.enabled && voice.supported

                                        ? <Volume2 size={20} />

                                        : <VolumeX size={20} />

                                    }

                                </button>


                                <button

                                    type="button"

                                    className="notification-close-button"

                                    aria-label="Close notifications"

                                    onClick={closePopup}

                                >

                                    <X size={22} />

                                </button>

                            </div>

                        </header>


                        <VoiceSettings

                            voice={voice}

                            unreadCount={unreadCount}

                        />


                        <div className="notification-toolbar">

                            <div

                                className="notification-filters"

                                role="group"

                                aria-label="Notification filters"

                            >

                                <button

                                    type="button"

                                    className={!unreadOnly ? "active" : ""}

                                    aria-pressed={!unreadOnly}

                                    onClick={() => changeFilter(false)}

                                >

                                    All notifications

                                </button>


                                <button

                                    type="button"

                                    className={unreadOnly ? "active" : ""}

                                    aria-pressed={unreadOnly}

                                    onClick={() => changeFilter(true)}

                                >

                                    Unread

                                </button>

                            </div>


                            <button

                                type="button"

                                className="notification-read-all"

                                disabled={busy || unreadCount === 0}

                                onClick={handleReadAll}

                            >

                                <CheckCheck size={17} />

                                Mark all as read

                            </button>


                            <button

                                type="button"

                                className="notification-refresh"

                                aria-label="Refresh notifications"

                                disabled={busy || loading}

                                onClick={refreshNotifications}

                            >

                                <RefreshCw

                                    size={18}

                                    className={loading ? "notification-spin" : ""}

                                />

                            </button>

                        </div>


                        {actionError && (

                            <div

                                className="notification-error"

                                role="alert"

                            >

                                <AlertCircle size={18} />

                                {actionError}

                            </div>

                        )}


                        <div

                            className="notification-list"

                            aria-busy={loading}

                        >

                            {loading && notifications.length === 0 ? (

                                <div className="notification-loading">

                                    <LoaderCircle

                                        size={28}

                                        className="notification-spin"

                                    />

                                    Loading notifications...

                                </div>

                            ) : error ? (

                                <div className="notification-error">

                                    <AlertCircle size={24} />

                                    <p>{error}</p>


                                    <button

                                        type="button"

                                        onClick={refreshNotifications}

                                    >

                                        Retry

                                    </button>

                                </div>

                            ) : notifications.length === 0 ? (

                                <NotificationEmpty

                                    unreadOnly={unreadOnly}

                                />

                            ) : (

                                notifications.map(notification => (

                                    <SmartNotificationCard

                                        key={notification.id}

                                        notification={notification}

                                        onRead={handleRead}

                                        onDelete={handleDelete}

                                        onNavigate={closePopup}

                                        disabled={busy}

                                    />

                                ))

                            )}

                        </div>


                        {totalPages > 1 && (

                            <footer className="notification-pagination">

                                <button

                                    type="button"

                                    aria-label="Previous page"

                                    disabled={page === 0 || loading}

                                    onClick={() => changePage(page - 1)}

                                >

                                    <ChevronLeft size={19} />

                                </button>


                                <span>

                                    Page {page + 1} of {totalPages}

                                </span>


                                <button

                                    type="button"

                                    aria-label="Next page"

                                    disabled={

                                        page + 1 >= totalPages

                                        ||

                                        loading

                                    }

                                    onClick={() => changePage(page + 1)}

                                >

                                    <ChevronRight size={19} />

                                </button>

                            </footer>

                        )}

                    </div>

                )}

            </dialog>

        </div>

    );
}