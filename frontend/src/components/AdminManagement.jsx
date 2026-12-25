import {
    useEffect,
    useId,
    useMemo,
    useState,
} from "react";

import {
    ChefHat,
    Bike,
    Utensils,
    Plus,
    RefreshCw,
    Search,
    CheckCircle2,
    AlertCircle,
    Layers3,
    Trash2,
    RotateCcw,
    LoaderCircle,
    ImagePlus,
    X,
    Wallet,
    Leaf,
    Drumstick,
    Clock3,
    Package,
    PackageCheck,
    Sparkles,
    MapPin,
    Radio,
} from "lucide-react";

import {
    getManagedItems,
    getManagedImages,
} from "../api/adminManagement";

import { getApiError } from "../api/client";

import {
    CreateManagementModal,
    ConfirmManagementModal,
    EditManagementImageModal,
} from "./AdminManagementForm";

import {
    ManagementAvatar,
    isAllowedImage,
} from "./AdminImagePicker";

import SmartFoodImage from "./FoodImage";

import "../styles/components/AdminDirectoryPolish.css";


const CONFIG = {

    restaurants: {

        title: "Restaurant directory",

        singular: "restaurant",

        icon: ChefHat,
    },

    riders: {

        title: "Rider directory",

        singular: "rider",

        icon: Bike,
    },

    food: {

        title: "Food catalogue",

        singular: "food item",

        icon: Utensils,
    },
};


// ==========================================
// UNIQUE IDENTITIES
// ==========================================

function shortId(id) {

    return String(id || "")

        .slice(0, 8)

        .toUpperCase();
}


function buildIdentityMap(items) {

    const counts = new Map();

    for (const item of items) {

        const prefix =
            shortId(item.id);

        counts.set(

            prefix,

            (counts.get(prefix) || 0) + 1
        );
    }

    return Object.fromEntries(

        items.map(item => {

            const prefix =
                shortId(item.id);

            return [

                item.id,

                counts.get(prefix) > 1

                    ? item.id

                    : prefix,
            ];
        })
    );
}


// ==========================================
// AVAILABILITY
// ==========================================

function isRemoved(type, item) {

    return type === "food"

        ? item.available === false

        : item.admin_removed === true;
}


function isAvailable(type, item) {

    if (isRemoved(type, item)) {

        return false;
    }

    if (type === "restaurants") {

        return Boolean(

            item.enabled &&

            item.accepting_orders
        );
    }

    if (type === "riders") {

        return Boolean(

            item.enabled &&

            item.available &&

            item.online === true &&

            Number(item.free_slots) > 0
        );
    }

    return Boolean(

        item.available &&

        !item.restaurant_removed
    );
}


// ==========================================
// TOP INTERACTIVE KPI
// ==========================================

function ManagementKpi({

    icon: Icon,

    label,

    value,

    color,

    selected,

    onClick,

}) {

    return (

        <button

            type="button"

            className={

                `am-kpi am-tone-${color} am-kpi-button`

                + (selected ? " am-kpi-selected" : "")
            }

            aria-pressed={selected}

            onClick={onClick}
        >

            <span className="am-kpi-icon">

                <Icon size={25} />

            </span>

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
// STATUS BADGE
// ==========================================

function StatusBadge({

    type,

    item,

}) {

    if (isRemoved(type, item)) {

        return (

            <span className="am-status am-status-removed">

                Removed

            </span>
        );
    }

    if (type === "riders") {

        if (
            !item.enabled ||

            !item.available
        ) {

            return (

                <span className="am-status am-status-removed">

                    Unavailable

                </span>
            );
        }

        if (item.online === null) {

            return (

                <span className="am-status am-status-warning">

                    GPS unknown

                </span>
            );
        }

        if (!item.online) {

            return (

                <span className="am-status am-status-warning">

                    Offline

                </span>
            );
        }

        if (Number(item.free_slots) <= 0) {

            return (

                <span className="am-status am-status-warning">

                    At capacity

                </span>
            );
        }

        return (

            <span className="am-status am-status-active">

                Available

            </span>
        );
    }

    if (!isAvailable(type, item)) {

        return (

            <span className="am-status am-status-warning">

                Unavailable

            </span>
        );
    }

    return (

        <span className="am-status am-status-active">

            Active

        </span>
    );
}


// ==========================================
// FULL-WIDTH FOOD PHOTO
// ==========================================

function FoodPhoto({

    item,

    image,

}) {

    const [failedSources, setFailedSources] =
        useState([]);


    useEffect(() => {

        setFailedSources([]);

    }, [

        image,

        item.food_key,
    ]);


    const localImage =

        `/food/${encodeURIComponent(item.food_key)}.jpg`;


    const sources = [

        isAllowedImage(image) ? image : null,

        localImage,

    ].filter(Boolean);


    const source = sources.find(

        value => !failedSources.includes(value)
    );


    return (

        <div className="am-food-photo">

            {source ? (

                <img

                    src={source}

                    alt={item.name}

                    loading="lazy"

                    referrerPolicy="no-referrer"

                    onError={() =>

                        setFailedSources(previous =>

                            [...previous, source]
                        )
                    }
                />

            ) : (

                <SmartFoodImage

                    item={{

                        ...item,

                        foodKey: item.food_key,

                        imageUrl: localImage,
                    }}
                />
            )}

        </div>
    );
}


// ==========================================
// MINI KPI CONFIGURATION
// ==========================================

function getMetrics(type, item) {

    if (type === "restaurants") {

        return [

            {

                key: "food",

                icon: Utensils,

                color: "blue",

                value: item.food_count,

                label: "Menu items",

                detail:

                    `${item.food_count} menu items are marked available at this restaurant.`,
            },

            {

                key: "orders",

                icon: Package,

                color: "gold",

                value: item.active_orders,

                label: "Active orders",

                detail:

                    `${item.active_orders} orders have not been delivered or cancelled.`,
            },

            {

                key: "mode",

                icon: Sparkles,

                color: "green",

                value: item.auto_managed

                    ? "Auto"

                    : "Manual",

                label: "Kitchen mode",

                detail: item.auto_managed

                    ? "Automatic kitchen processing is configured."

                    : "The restaurant manages order status manually.",
            },
        ];
    }


    if (type === "riders") {

        return [

            {

                key: "capacity",

                icon: Layers3,

                color: "blue",

                value: item.capacity,

                label: "Capacity",

                detail:

                    `This rider can reserve up to ${item.capacity} delivery slots.`,
            },

            {

                key: "reserved",

                icon: Package,

                color: "gold",

                value: item.occupied_slots,

                label: "Reserved",

                detail:

                    `${item.occupied_slots} delivery slots are currently reserved.`,
            },

            {

                key: "free",

                icon: PackageCheck,

                color: "green",

                value: item.free_slots,

                label: "Free slots",

                detail:

                    `${item.free_slots} capacity slots remain. Rider availability and GPS presence are also required for dispatch.`,
            },
        ];
    }


    return [

        {

            key: "price",

            icon: Wallet,

            color: "blue",

            value:

                Number(item.price).toFixed(2),

            label: "Price · TC",

            detail:

                `Catalogue price: ${Number(item.price).toFixed(2)} Tomato Coins.`,
        },

        {

            key: "type",

            icon: item.vegetarian

                ? Leaf

                : Drumstick,

            color: item.vegetarian

                ? "green"

                : "red",

            value: item.vegetarian

                ? "Veg"

                : "Non-veg",

            label: "Food type",

            detail: item.vegetarian

                ? "Marked vegetarian in the restaurant catalogue."

                : "Marked non-vegetarian in the restaurant catalogue.",
        },

        {

            key: "prep",

            icon: Clock3,

            color: "gold",

            value:

                `${item.preparation_seconds}s`,

            label: "Preparation",

            detail:

                `Configured preparation time: ${item.preparation_seconds} seconds.`,
        },
    ];
}


// ==========================================
// INTERACTIVE MINI KPI
// ==========================================

function FactTile({

    metric,

    selected,

    panelId,

    onClick,

}) {

    const Icon = metric.icon;


    return (

        <button

            type="button"

            className={

                `am-fact am-fact-${metric.color}`

                + (

                    selected

                        ? " am-fact-selected"

                        : ""
                )
            }

            aria-expanded={selected}

            aria-controls={
                selected ? panelId : undefined
            }

            onClick={onClick}
        >

            <span className="am-fact-icon">

                <Icon

                    size={21}

                    strokeWidth={1.9}
                />

            </span>


            <strong>

                {metric.value}

            </strong>


            <span className="am-fact-label">

                {metric.label}

            </span>

        </button>
    );
}


// ==========================================
// DIRECTORY CARD
// ==========================================

function ManagementCard({

    item,

    type,

    identity,

    image,

    onAction,

    onEditImage,

}) {

    const [selectedMetric, setSelectedMetric] =
        useState(null);


    const panelId =
        useId();


    const removed =
        isRemoved(type, item);


    const isFood =
        type === "food";


    const metrics =
        getMetrics(type, item);


    const activeMetric =
        metrics.find(

            metric =>

                metric.key === selectedMetric
        );


    const removalBlocked =

        !removed && (

            (
                type === "restaurants"

                && Number(item.active_orders) > 0
            )

            ||

            (
                type === "riders"

                && Number(item.occupied_slots) > 0
            )
        );


    const restoreBlocked =

        removed &&

        isFood &&

        item.restaurant_removed;


    return (

        <article

            className={

                "am-item-card am-premium-card"

                + (

                    isFood

                        ? " am-premium-food-card"

                        : " am-premium-actor-card"
                )

                + (

                    removed

                        ? " am-item-removed"

                        : ""
                )
            }
        >

            {/* FOOD IMAGE */}

            {isFood && (

                <FoodPhoto

                    item={item}

                    image={image}
                />
            )}


            {/* CARD HEADER */}

            <div className="am-item-header am-premium-header">

                {!isFood && (

                    <ManagementAvatar

                        type={type}

                        image={image}

                        name={item.name}
                    />
                )}


                <div className="am-item-name">

                    <h3>

                        {item.name}

                    </h3>


                    {!isFood && (

                        <div

                            className="am-identity"

                            title={`Full ID: ${item.id}`}
                        >

                            (#{identity})

                        </div>
                    )}


                    <span

                        className="am-identity-email"

                        title={

                            isFood

                                ? item.restaurant_name

                                : item.email
                        }
                    >

                        {isFood

                            ? item.restaurant_name

                            : item.email}

                    </span>

                </div>


                <StatusBadge

                    type={type}

                    item={item}
                />

            </div>


            {/* PREMIUM MINI KPIS */}

            <div className="am-premium-facts">

                {metrics.map(metric => (

                    <FactTile

                        key={metric.key}

                        metric={metric}

                        panelId={panelId}

                        selected={

                            selectedMetric === metric.key
                        }

                        onClick={() =>

                            setSelectedMetric(previous =>

                                previous === metric.key

                                    ? null

                                    : metric.key
                            )
                        }
                    />
                ))}

            </div>


            {/* SELECTED KPI DETAILS */}

            {activeMetric && (

                <div

                    id={panelId}

                    className="am-fact-details"
                >

                    <span>

                        {activeMetric.detail}

                    </span>


                    <button

                        type="button"

                        aria-label="Close KPI details"

                        onClick={() =>

                            setSelectedMetric(null)
                        }
                    >

                        <X size={16} />

                    </button>

                </div>
            )}


            {/* RESTAURANT LOCATION */}

            {type === "restaurants" && (

                <p className="am-premium-detail">

                    <MapPin size={15} />

                    <span>

                        {Number(item.lat).toFixed(5)}

                        {", "}

                        {Number(item.lng).toFixed(5)}

                    </span>

                </p>
            )}


            {/* RIDER CONFIGURATION */}

            {type === "riders" && (

                <p className="am-premium-detail">

                    <Radio size={15} />

                    <span>

                        {item.simulation_enabled

                            ? "Autonomous simulation configured"

                            : "Simulation disabled"}

                    </span>

                </p>
            )}


            {/* FOOD DETAILS */}

            {isFood && (

                <>

                    <p className="am-premium-detail">

                        <Utensils size={15} />

                        <span>

                            {item.category}

                        </span>

                    </p>


                    {item.description && (

                        <p className="am-item-description">

                            {item.description}

                        </p>
                    )}

                </>
            )}


            {/* CARD ACTIONS */}

            <footer className="am-item-footer am-premium-footer">

                {removalBlocked && (

                    <small>

                        Active orders or reservations

                    </small>
                )}


                {restoreBlocked && (

                    <small>

                        Restore restaurant first

                    </small>
                )}


                <button

                    type="button"

                    className="am-secondary-button"

                    onClick={() =>

                        onEditImage(item)
                    }
                >

                    <ImagePlus size={17} />

                    Change image

                </button>


                <button

                    type="button"

                    className={

                        removed

                            ? "am-restore-button"

                            : "am-remove-button"
                    }

                    disabled={

                        removalBlocked

                        || restoreBlocked
                    }

                    onClick={() =>

                        onAction(item, removed)
                    }
                >

                    {removed

                        ? <RotateCcw size={17} />

                        : <Trash2 size={17} />}


                    {removed

                        ? "Restore"

                        : "Remove"}

                </button>

            </footer>

        </article>
    );
}


// ==========================================
// MANAGEMENT PAGE
// ==========================================

export default function AdminManagement({ type }) {

    const config =
        CONFIG[type];


    const Icon =
        config.icon;


    const [items, setItems] =
        useState([]);

    const [restaurants, setRestaurants] =
        useState([]);

    const [images, setImages] =
        useState({});

    const [loading, setLoading] =
        useState(true);

    const [error, setError] =
        useState("");

    const [imageError, setImageError] =
        useState("");

    const [success, setSuccess] =
        useState(null);

    const [search, setSearch] =
        useState("");

    const [filter, setFilter] =
        useState("ALL");

    const [refresh, setRefresh] =
        useState(0);

    const [creating, setCreating] =
        useState(false);

    const [editingImage, setEditingImage] =
        useState(null);

    const [confirmation, setConfirmation] =
        useState(null);


    // ======================================
    // LOAD DIRECTORY
    // ======================================

    useEffect(() => {

        const controller =
            new AbortController();


        let timer;


        async function load() {

            if (controller.signal.aborted) {

                return;
            }

            setLoading(true);


            try {

                const requests = [

                    getManagedItems(

                        type,

                        controller.signal
                    ),
                ];


                if (type === "food") {

                    requests.push(

                        getManagedItems(

                            "restaurants",

                            controller.signal
                        )
                    );
                }


                const results =
                    await Promise.all(requests);


                if (controller.signal.aborted) {

                    return;
                }


                setItems(results[0]);

                setRestaurants(
                    results[1] || []
                );

                setError("");

            } catch (exception) {

                if (!controller.signal.aborted) {

                    setError(
                        getApiError(exception)
                    );
                }

            } finally {

                if (!controller.signal.aborted) {

                    setLoading(false);


                    timer = setTimeout(

                        load,

                        10000
                    );
                }
            }
        }


        load();


        return () => {

            controller.abort();

            clearTimeout(timer);
        };

    }, [type, refresh]);


    // ======================================
    // LOAD IMAGES SEPARATELY
    // ======================================

    useEffect(() => {

        const controller =
            new AbortController();


        async function loadImages() {

            try {

                const result =

                    await getManagedImages(

                        type,

                        controller.signal
                    );


                if (!controller.signal.aborted) {

                    setImages(result);

                    setImageError("");
                }

            } catch (exception) {

                if (!controller.signal.aborted) {

                    setImageError(

                        getApiError(exception)
                    );
                }
            }
        }


        loadImages();


        return () =>

            controller.abort();

    }, [type, refresh]);


    // ======================================
    // SEARCH AND FILTER
    // ======================================

    const identityMap = useMemo(

        () => buildIdentityMap(items),

        [items]
    );


    const visible = useMemo(() => {

        const query =
            search.trim().toLowerCase();


        return items.filter(item => {

            const matched = [

                item.name,

                item.email,

                item.category,

                item.restaurant_name,

                item.food_key,

                item.id,

                `#${identityMap[item.id]}`,

            ].some(value =>

                String(value ?? "")

                    .toLowerCase()

                    .includes(query)
            );


            if (!matched) {

                return false;
            }


            if (filter === "AVAILABLE") {

                return isAvailable(type, item);
            }


            if (filter === "REMOVED") {

                return isRemoved(type, item);
            }


            return true;
        });

    }, [

        items,

        type,

        search,

        filter,

        identityMap,
    ]);


    const available =
        items.filter(item =>

            isAvailable(type, item)
        ).length;


    const removed =
        items.filter(item =>

            isRemoved(type, item)
        ).length;


    function shownValue(value) {

        if (items.length === 0) {

            if (loading) {

                return "...";
            }

            if (error) {

                return "—";
            }
        }

        return value;
    }


    // ======================================
    // CREATE SUCCESS
    // ======================================

    function handleCreated(result) {

        setCreating(false);


        setSuccess({

            message:

                `${config.singular} added successfully.`,

            email:
                result.email || null,

            id:
                result.id,
        });


        setRefresh(value => value + 1);
    }


    // ======================================
    // IMAGE UPDATE SUCCESS
    // ======================================

    function handleImageUpdated(id, image) {

        setImages(previous => ({

            ...previous,

            [id]: image || null,
        }));


        setEditingImage(null);


        setSuccess({

            message:
                "Image updated successfully.",
        });


        setRefresh(value => value + 1);
    }


    // ======================================
    // REMOVE / RESTORE SUCCESS
    // ======================================

    function handleActionComplete() {

        setSuccess({

            message:

                confirmation.restoring

                    ? "Item restored successfully."

                    : "Item removed successfully.",
        });


        setConfirmation(null);


        setRefresh(value => value + 1);
    }


    return (

        <main className="am-management">


            {/* PAGE TITLE */}

            <header className="am-page-heading">

                <h1>{config.title}</h1>

            </header>


            {/* INTERACTIVE SUMMARY KPIS */}

            <section className="am-kpi-grid">

                <ManagementKpi

                    icon={Icon}

                    label={

                        type === "food"

                            ? "Total food items"

                            : `Total ${type}`
                    }

                    value={shownValue(items.length)}

                    color="purple"

                    selected={filter === "ALL"}

                    onClick={() => setFilter("ALL")}
                />


                <ManagementKpi

                    icon={CheckCircle2}

                    label="Available"

                    value={shownValue(available)}

                    color="green"

                    selected={
                        filter === "AVAILABLE"
                    }

                    onClick={() =>
                        setFilter("AVAILABLE")
                    }
                />


                <ManagementKpi

                    icon={Layers3}

                    label="Removed"

                    value={shownValue(removed)}

                    color="gold"

                    selected={
                        filter === "REMOVED"
                    }

                    onClick={() =>
                        setFilter("REMOVED")
                    }
                />

            </section>


            {/* SEARCH AND ACTIONS */}

            <div className="am-toolbar">

                <label className="am-search">

                    <Search size={19} />

                    <input

                        type="search"

                        value={search}

                        placeholder="Search by name or ID..."

                        aria-label="Search directory"

                        onChange={event =>

                            setSearch(
                                event.target.value
                            )
                        }
                    />

                </label>


                <div className="am-filters">

                    {[

                        ["ALL", "All"],

                        ["AVAILABLE", "Available"],

                        ["REMOVED", "Removed"],

                    ].map(([value, label]) => (

                        <button

                            key={value}

                            type="button"

                            className={

                                filter === value

                                    ? "active"

                                    : ""
                            }

                            aria-pressed={
                                filter === value
                            }

                            onClick={() =>

                                setFilter(value)
                            }
                        >

                            {label}

                        </button>
                    ))}

                </div>


                <button

                    type="button"

                    className="am-secondary-button"

                    disabled={loading}

                    onClick={() =>

                        setRefresh(value => value + 1)
                    }
                >

                    <RefreshCw

                        size={17}

                        className={
                            loading ? "am-spin" : ""
                        }
                    />

                    Refresh

                </button>


                <button

                    type="button"

                    className="am-primary-button"

                    disabled={

                        type === "food"

                        && restaurants.length === 0
                    }

                    onClick={() =>

                        setCreating(true)
                    }
                >

                    <Plus size={19} />

                    Add {config.singular}

                </button>

            </div>


            {/* SUCCESS MESSAGE */}

            {success && (

                <div

                    className="am-success"

                    role="status"
                >

                    <CheckCircle2 size={22} />


                    <div>

                        <strong>{success.message}</strong>


                        {success.id && (

                            <p>

                                ID: #{shortId(success.id)}

                            </p>
                        )}


                        {success.email && (

                            <p>

                                Login email:

                                {" "}

                                <code>{success.email}</code>

                            </p>
                        )}

                    </div>


                    <button

                        type="button"

                        className="am-icon-button"

                        aria-label="Dismiss notification"

                        onClick={() =>

                            setSuccess(null)
                        }
                    >

                        <X size={17} />

                    </button>

                </div>
            )}


            {/* API ERRORS */}

            {error && (

                <div

                    className="am-error"

                    role="alert"
                >

                    <AlertCircle size={20} />

                    <span>{error}</span>

                </div>
            )}


            {imageError && (

                <div

                    className="am-error"

                    role="alert"
                >

                    <AlertCircle size={20} />

                    <span>

                        Image data unavailable.

                        {" "}

                        {imageError}

                    </span>

                </div>
            )}


            {/* DIRECTORY GRID */}

            {loading && items.length === 0 ? (

                <div className="am-empty">

                    <LoaderCircle

                        size={35}

                        className="am-spin"
                    />

                    Loading directory...

                </div>

            ) : visible.length === 0 ? (

                <div className="am-empty">

                    <Icon size={42} />

                    <h3>

                        {error

                            ? "Directory unavailable"

                            : "No matching records"}

                    </h3>

                </div>

            ) : (

                <section

                    className={

                        `am-item-grid am-grid-${type}`
                    }
                >

                    {visible.map(item => (

                        <ManagementCard

                            key={item.id}

                            type={type}

                            item={item}

                            identity={identityMap[item.id]}

                            image={images[item.id] || null}

                            onEditImage={setEditingImage}

                            onAction={(selected, restoring) =>

                                setConfirmation({

                                    item: selected,

                                    restoring,
                                })
                            }
                        />

                    ))}

                </section>
            )}


            {/* CREATE FORM */}

            {creating && (

                <CreateManagementModal

                    type={type}

                    restaurants={restaurants}

                    onClose={() =>

                        setCreating(false)
                    }

                    onComplete={handleCreated}
                />
            )}


            {/* IMAGE EDITOR */}

            {editingImage && (

                <EditManagementImageModal

                    key={editingImage.id}

                    type={type}

                    item={editingImage}

                    image={

                        images[editingImage.id] || null
                    }

                    onClose={() =>

                        setEditingImage(null)
                    }

                    onComplete={handleImageUpdated}
                />
            )}


            {/* REMOVE / RESTORE CONFIRMATION */}

            {confirmation && (

                <ConfirmManagementModal

                    type={type}

                    item={confirmation.item}

                    restoring={confirmation.restoring}

                    onClose={() =>

                        setConfirmation(null)
                    }

                    onComplete={handleActionComplete}
                />
            )}

        </main>
    );
}