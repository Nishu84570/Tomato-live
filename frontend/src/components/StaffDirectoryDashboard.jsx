import {
    useEffect,
    useMemo,
    useState,
} from "react";

import {
    useSearchParams,
} from "react-router-dom";

import {
    LayoutDashboard,
    ChefHat,
    Bike,
    Users,
    Search,
    RefreshCw,
    CircleCheck,
    Package,
    Layers3,
    Zap,
    Clock3,
    Utensils,
    AlertCircle,
    LoaderCircle,
} from "lucide-react";

import api, {
    getApiError,
} from "../api/client";

import {
    useAuth,
} from "../context/AuthContext";

import {
    ManagementAvatar,
} from "./AdminImagePicker";

import "../styles/components/StaffDirectoryDashboard.css";


const REFRESH_INTERVAL = 2000;


// ==========================================
// KPI COMPONENT
// ==========================================

function DirectoryKpi({
    icon: Icon,
    value,
    label,
    color,
    selected,
    onClick,
}) {

    return (

        <button
            type="button"
            className={
                `sd-kpi sd-${color}` +
                (selected ? " sd-selected" : "")
            }
            aria-pressed={selected}
            onClick={onClick}
        >

            <div className="sd-kpi-icon">

                <Icon size={27} />

            </div>

            <strong>
                {value}
            </strong>

            <span>
                {label}
            </span>

        </button>

    );
}


// ==========================================
// MINI KPI
// ==========================================

function MiniKpi({
    icon: Icon,
    value,
    label,
    color,
}) {

    return (

        <div className={`sd-mini-kpi sd-${color}`}>

            <Icon size={19} />

            <strong>
                {value ?? "—"}
            </strong>

            <span>
                {label}
            </span>

        </div>

    );
}


// ==========================================
// DIRECTORY CARD
// ==========================================

function DirectoryCard({
    actor,
    role,
    currentUserId,
    duplicateId,
}) {

    const isRider =
        role === "RIDER";

    const isCurrentUser =
        actor.id === currentUserId;

    const shortId =
        String(actor.id)
            .slice(0, 8)
            .toUpperCase();

    const availabilityLabel = isRider
        ? actor.available
            ? "Dispatch enabled"
            : "Unavailable"
        : actor.available
            ? "Accepting orders"
            : "Unavailable";

    const utilization =
        actor.capacity > 0
            ? Math.max(
                0,
                Math.min(
                    100,
                    (
                        actor.occupiedSlots /
                        actor.capacity
                    ) * 100
                )
            )
            : 0;

    return (

        <article className="sd-actor-card">

            <div className="sd-card-header">

                <div className="sd-avatar">

                    <ManagementAvatar
                        type={
                            isRider
                                ? "riders"
                                : "restaurants"
                        }
                        image={actor.image}
                        name={actor.name}
                    />

                </div>

                <div className="sd-actor-details">

                    <h3>
                        {actor.name}
                    </h3>

                    <span
                        className="sd-identity"
                        title={actor.id}
                    >
                        (#{
                            duplicateId
                                ? actor.id.toUpperCase()
                                : shortId
                        })
                    </span>

                    {isCurrentUser && (

                        <span className="sd-you-badge">

                            Your account

                        </span>

                    )}

                </div>

                <span
                    className={
                        actor.available
                            ? "sd-active-badge"
                            : "sd-inactive-badge"
                    }
                >

                    <span />

                    {availabilityLabel}

                </span>

            </div>


            {/* RIDER METRICS */}

            {isRider ? (

                <>

                    <div className="sd-mini-grid">

                        <MiniKpi
                            icon={Layers3}
                            value={actor.capacity}
                            label="Capacity"
                            color="blue"
                        />

                        <MiniKpi
                            icon={Package}
                            value={actor.occupiedSlots}
                            label="Reserved slots"
                            color="amber"
                        />

                        <MiniKpi
                            icon={CircleCheck}
                            value={actor.freeSlots}
                            label="Free slots"
                            color="green"
                        />

                    </div>

                    <div className="sd-capacity-section">

                        <div className="sd-capacity-label">

                            <span>
                                Capacity utilization
                            </span>

                            <strong>
                                {Math.round(utilization)}%
                            </strong>

                        </div>

                        <div
                            className="sd-capacity-track"
                            role="progressbar"
                            aria-label="Capacity utilization"
                            aria-valuemin={0}
                            aria-valuemax={100}
                            aria-valuenow={
                                Math.round(utilization)
                            }
                        >

                            <div
                                style={{
                                    width: `${utilization}%`,
                                }}
                            />

                        </div>

                    </div>

                </>

            ) : (

                /* RESTAURANT METRICS */

                <div className="sd-mini-grid">

                    <MiniKpi
                        icon={Utensils}
                        value={actor.foodItems}
                        label="Food items"
                        color="blue"
                    />

                    <MiniKpi
                        icon={Package}
                        value={actor.activeOrders}
                        label="Kitchen orders"
                        color="amber"
                    />

                    <MiniKpi
                        icon={Zap}
                        value={
                            actor.autoManaged
                                ? "Auto"
                                : "Manual"
                        }
                        label="Kitchen mode"
                        color="green"
                    />

                </div>

            )}

        </article>

    );
}


// ==========================================
// STAFF DIRECTORY
// ==========================================

function StaffDirectory({
    role,
    active,
    currentUserId,
}) {

    const isRider =
        role === "RIDER";

    const endpoint = isRider
        ? "/rider-dashboard/directory"
        : "/restaurants/directory";

    const [actors, setActors] =
        useState(null);

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");

    const [search, setSearch] =
        useState("");

    const [filter, setFilter] =
        useState("ALL");

    const [revision, setRevision] =
        useState(0);

    const [lastUpdated, setLastUpdated] =
        useState(null);


    // ======================================
    // AUTOMATIC DIRECTORY REFRESH
    // ======================================

    useEffect(() => {

        if (!active) {
            return;
        }

        const controller =
            new AbortController();

        let timer;

        async function refreshDirectory() {

            if (controller.signal.aborted) {
                return;
            }

            if (document.hidden) {

                timer = setTimeout(
                    refreshDirectory,
                    REFRESH_INTERVAL
                );

                return;
            }

            try {

                const { data } = await api.get(
                    endpoint,
                    {
                        signal: controller.signal,
                    }
                );

                if (controller.signal.aborted) {
                    return;
                }

                if (!Array.isArray(data)) {
                    throw new Error(
                        "Invalid directory response."
                    );
                }

                setActors(data);

                setError("");

                setLastUpdated(new Date());

            } catch (exception) {

                if (!controller.signal.aborted) {

                    setError(
                        getApiError(exception) ||
                        "Unable to refresh directory."
                    );
                }

            } finally {

                if (!controller.signal.aborted) {

                    setLoading(false);

                    timer = setTimeout(
                        refreshDirectory,
                        REFRESH_INTERVAL
                    );
                }
            }
        }

        refreshDirectory();

        function handleVisibilityChange() {

            if (!document.hidden) {

                setRevision(
                    previous => previous + 1
                );
            }
        }

        document.addEventListener(
            "visibilitychange",
            handleVisibilityChange
        );

        return () => {

            controller.abort();

            clearTimeout(timer);

            document.removeEventListener(
                "visibilitychange",
                handleVisibilityChange
            );
        };

    }, [
        active,
        endpoint,
        revision,
    ]);


    // ======================================
    // DIRECTORY STATISTICS
    // ======================================

    const list = actors || [];

    const stats = useMemo(() => {

        const rows = actors || [];

        const available = rows.filter(
            actor => actor.available
        ).length;

        return {

            total: rows.length,

            available,

            unavailable:
                rows.length - available,

            freeSlots: rows.reduce(
                (sum, actor) =>
                    sum +
                    (
                        actor.available
                            ? Number(actor.freeSlots || 0)
                            : 0
                    ),
                0
            ),

            foodItems: rows.reduce(
                (sum, actor) =>
                    sum +
                    Number(actor.foodItems || 0),
                0
            ),

        };

    }, [actors]);


    // ======================================
    // ID COLLISION DETECTION
    // ======================================

    const duplicatedIds = useMemo(() => {

        const counts = new Map();

        for (const actor of actors || []) {

            const shortId =
                String(actor.id).slice(0, 8);

            counts.set(
                shortId,
                (counts.get(shortId) || 0) + 1
            );
        }

        return counts;

    }, [actors]);


    // ======================================
    // SEARCH AND FILTER
    // ======================================

    const visibleActors = list.filter(actor => {

        if (
            filter === "AVAILABLE" &&
            !actor.available
        ) {
            return false;
        }

        if (
            filter === "UNAVAILABLE" &&
            actor.available
        ) {
            return false;
        }

        const query =
            search.trim().toLowerCase();

        if (!query) {
            return true;
        }

        return (
            actor.name
                .toLowerCase()
                .includes(query) ||

            String(actor.id)
                .toLowerCase()
                .includes(query.replace("#", ""))
        );
    });


    function refresh() {

        setRevision(
            previous => previous + 1
        );
    }


    return (

        <section className="sd-directory">

            <header className="sd-directory-header">

                <h1 className="sd-gradient-heading">

                    {isRider
                        ? "Rider directory"
                        : "Restaurant directory"
                    }

                </h1>

                <div className="sd-header-actions">

                    <span
                        className={
                            !error && lastUpdated
                                ? "sd-live-status"
                                : "sd-sync-status"
                        }
                    >

                        <span className="sd-live-dot" />

                        {error
                            ? "Connection interrupted"
                            : lastUpdated
                                ? "Auto-sync on"
                                : "Connecting..."
                        }

                    </span>

                    <button
                        type="button"
                        className="sd-refresh"
                        onClick={refresh}
                        aria-label="Refresh directory"
                    >

                        <RefreshCw size={18} />

                    </button>

                </div>

            </header>


            {/* MAIN KPI SECTION */}

            <div className="sd-kpi-grid">

                <DirectoryKpi
                    icon={isRider ? Bike : ChefHat}
                    value={actors ? stats.total : "—"}
                    label={
                        isRider
                            ? "Registered riders"
                            : "Total restaurants"
                    }
                    color="purple"
                    selected={filter === "ALL"}
                    onClick={() =>
                        setFilter("ALL")
                    }
                />

                <DirectoryKpi
                    icon={CircleCheck}
                    value={
                        actors
                            ? stats.available
                            : "—"
                    }
                    label={
                        isRider
                            ? "Dispatch enabled"
                            : "Accepting orders"
                    }
                    color="green"
                    selected={
                        filter === "AVAILABLE"
                    }
                    onClick={() =>
                        setFilter("AVAILABLE")
                    }
                />

                <DirectoryKpi
                    icon={Clock3}
                    value={
                        actors
                            ? stats.unavailable
                            : "—"
                    }
                    label="Unavailable"
                    color="amber"
                    selected={
                        filter === "UNAVAILABLE"
                    }
                    onClick={() =>
                        setFilter("UNAVAILABLE")
                    }
                />

            </div>


            {/* SEARCH BAR */}

            <div className="sd-directory-toolbar">

                <h2>

                    {isRider
                        ? "All riders"
                        : "All restaurants"
                    }

                </h2>

                <div className="sd-search">

                    <Search size={19} />

                    <input
                        type="search"
                        placeholder={
                            isRider
                                ? "Search riders by name or ID"
                                : "Search restaurants by name or ID"
                        }
                        aria-label="Search directory"
                        value={search}
                        onChange={event =>
                            setSearch(event.target.value)
                        }
                    />

                </div>

            </div>


            {/* ERROR STATE */}

            {error && (

                <div
                    className="sd-error"
                    role="alert"
                >

                    <AlertCircle size={20} />

                    <span>
                        {error}

                        {actors &&
                            " Showing the last successful update."
                        }
                    </span>

                    <button
                        type="button"
                        onClick={refresh}
                    >
                        Retry
                    </button>

                </div>

            )}


            {/* DIRECTORY CARDS */}

            {loading && !actors ? (

                <div className="sd-empty">

                    <LoaderCircle
                        size={36}
                        className="sd-spin"
                    />

                    <h3>
                        Loading directory...
                    </h3>

                </div>

            ) : actors && visibleActors.length === 0 ? (

                <div className="sd-empty">

                    <Users size={42} />

                    <h3>
                        No matching accounts
                    </h3>

                    <button
                        type="button"
                        className="sd-refresh"
                        onClick={() => {

                            setFilter("ALL");

                            setSearch("");
                        }}
                    >

                        Clear filters

                    </button>

                </div>

            ) : (

                <div className="sd-directory-grid">

                    {visibleActors.map(actor => (

                        <DirectoryCard
                            key={actor.id}
                            actor={actor}
                            role={role}
                            currentUserId={
                                currentUserId
                            }
                            duplicateId={
                                duplicatedIds.get(
                                    String(actor.id)
                                        .slice(0, 8)
                                ) > 1
                            }
                        />

                    ))}

                </div>

            )}


            {/* ACTUAL LAST UPDATE */}

            {lastUpdated && (

                <div className="sd-last-updated">

                    <Clock3 size={14} />

                    Last synced at{" "}

                    {lastUpdated.toLocaleTimeString(
                        "en-IN"
                    )}

                </div>

            )}

        </section>

    );
}


// ==========================================
// DASHBOARD WRAPPER
// ==========================================

export default function StaffDirectoryDashboard({
    role,
    Workspace,
}) {

    const { user } = useAuth();

    const [searchParams, setSearchParams] =
        useSearchParams();

    const directoryActive =
        role === "RESTAURANT" || searchParams.get("view") === "directory";

    const isRider =
        role === "RIDER";


    function selectView(nextView) {

        setSearchParams(previous => {

            const next =
                new URLSearchParams(previous);

            if (nextView === "directory") {

                next.set("view", "directory");

            } else {

                next.delete("view");
            }

            return next;
        });
    }


    return (

        <div
            className="sd-shell"
            key={user?.id}
        >

            <nav
                className="sd-navigation"
                aria-label="Staff workspace navigation"
            >

                {isRider && (<button
                    type="button"
                    className={
                        !directoryActive
                            ? "sd-nav-active"
                            : ""
                    }
                    aria-pressed={!directoryActive}
                    onClick={() =>
                        selectView("workspace")
                    }
                >

                    <LayoutDashboard size={19} />

                    My workspace

                </button>)}

                <button
                    type="button"
                    className={
                        directoryActive
                            ? "sd-nav-active"
                            : ""
                    }
                    aria-pressed={directoryActive}
                    onClick={() =>
                        selectView("directory")
                    }
                >

                    {isRider
                        ? <Bike size={19} />
                        : <ChefHat size={19} />
                    }

                    {isRider
                        ? "All riders"
                        : "All restaurants"
                    }

                </button>

            </nav>


            {/* Preserve existing workspace state.
                This also keeps rider GPS sharing
                running when viewing the directory. */}

            {isRider && (<div hidden={directoryActive}>

                <Workspace />

            </div>)}


            <div hidden={!directoryActive}>

                <StaffDirectory
                    role={role}
                    active={directoryActive}
                    currentUserId={user?.id}
                />

            </div>

        </div>

    );
}