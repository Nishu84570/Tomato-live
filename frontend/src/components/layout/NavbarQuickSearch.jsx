import {
    useEffect,
    useId,
    useRef,
    useState,
} from "react";

import {
    useNavigate,
    useLocation,
} from "react-router-dom";

import {
    Search,
    X,
    ChefHat,
    ShoppingBag,
    Wallet,
    MapPin,
    Sparkles,
    Headphones,
    UserRound,
    LayoutDashboard,
    Bike,
    Utensils,
    Users,
    LogIn,
    UserPlus,
    CornerDownLeft,
    ArrowUp,
    ArrowDown,
} from "lucide-react";

import "../../styles/components/NavbarQuickSearch.css";


// =====================================================
// CUSTOMER SEARCH ACTIONS
// =====================================================

const CUSTOMER_ACTIONS = [
    {
        label: "Discover food",
        to: "/",
        icon: ChefHat,
        keywords: "home food menu restaurant discover",
    },
    {
        label: "Orders & Cart",
        to: "/orders",
        icon: ShoppingBag,
        keywords: "order cart basket purchase history",
    },
    {
        label: "Live tracking",
        to: "/tracking",
        icon: MapPin,
        keywords: "delivery rider location eta track",
    },
    {
        label: "My wallet",
        to: "/wallet",
        icon: Wallet,
        keywords: "wallet coins token balance payment",
    },
    {
        label: "Daily challenges",
        to: "/arena",
        icon: Sparkles,
        keywords: "earn quiz easy medium hard rewards",
    },
    {
        label: "AI support",
        to: "/support",
        icon: Headphones,
        keywords: "support help assistant chat",
    },
    {
        label: "My profile",
        to: "/workspace",
        icon: UserRound,
        keywords: "account profile name photo",
    },
];


// =====================================================
// ADMIN SEARCH ACTIONS
// =====================================================

const ADMIN_ACTIONS = [
    {
        label: "Homepage",
        to: "/",
        icon: ChefHat,
        keywords: "home food discover",
    },
    {
        label: "Operations",
        to: "/admin",
        icon: LayoutDashboard,
        keywords: "dashboard analytics orders operations",
    },
    {
        label: "Manage restaurants",
        to: "/admin?tab=restaurants",
        icon: ChefHat,
        keywords: "restaurant add remove kitchen",
    },
    {
        label: "Manage riders",
        to: "/admin?tab=riders",
        icon: Bike,
        keywords: "rider dispatch add remove delivery",
    },
    {
        label: "Manage food",
        to: "/admin?tab=food",
        icon: Utensils,
        keywords: "food item menu image price add remove",
    },
];


// =====================================================
// RESTAURANT SEARCH ACTIONS
// =====================================================

const RESTAURANT_ACTIONS = [
    {
        label: "Homepage",
        to: "/",
        icon: ChefHat,
        keywords: "home discover food",
    },
    {
        label: "Kitchen workspace",
        to: "/restaurant",
        icon: LayoutDashboard,
        keywords: "order kitchen preparation dashboard",
    },
    {
        label: "All restaurants",
        to: "/restaurant?view=directory",
        icon: Users,
        keywords: "restaurants directory list kitchen",
    },
];


// =====================================================
// RIDER SEARCH ACTIONS
// =====================================================

const RIDER_ACTIONS = [
    {
        label: "Homepage",
        to: "/",
        icon: ChefHat,
        keywords: "home discover",
    },
    {
        label: "Delivery workspace",
        to: "/rider",
        icon: Bike,
        keywords: "rider delivery order gps workspace",
    },
    {
        label: "All riders",
        to: "/rider?view=directory",
        icon: Users,
        keywords: "rider directory list capacity",
    },
];


// =====================================================
// GUEST SEARCH ACTIONS
// =====================================================

const GUEST_ACTIONS = [
    {
        label: "Discover food",
        to: "/",
        icon: ChefHat,
        keywords: "home food menu",
    },
    {
        label: "Sign in",
        to: "/login",
        icon: LogIn,
        keywords: "login account sign in",
    },
    {
        label: "Create account",
        to: "/register",
        icon: UserPlus,
        keywords: "register signup new account",
    },
];


// =====================================================
// ROLE CONFIGURATION
// =====================================================

const ROLE_ACTIONS = {

    CUSTOMER: CUSTOMER_ACTIONS,

    ADMIN: ADMIN_ACTIONS,

    RESTAURANT: RESTAURANT_ACTIONS,

    RIDER: RIDER_ACTIONS,

};


const ROLE_PLACEHOLDERS = {

    CUSTOMER: "Search orders, wallet, challenges...",

    ADMIN: "Search operations, restaurants, riders...",

    RESTAURANT: "Search kitchen, restaurants...",

    RIDER: "Search deliveries, riders...",

};


// =====================================================
// MAIN QUICK SEARCH COMPONENT
// =====================================================

export default function NavbarQuickSearch({
    role,
}) {

    const navigate = useNavigate();

    const location = useLocation();

    const titleId = useId();


    const dialogRef = useRef(null);

    const searchRef = useRef(null);

    const triggerRef = useRef(null);


    const [open, setOpen] =
        useState(false);

    const [query, setQuery] =
        useState("");

    const [activeIndex, setActiveIndex] =
        useState(0);


    // =================================================
    // AVAILABLE ROLE ACTIONS
    // =================================================

    const actions =
        ROLE_ACTIONS[role] ||
        GUEST_ACTIONS;


    const placeholder =
        ROLE_PLACEHOLDERS[role] ||
        "Quick search & navigation...";


    // =================================================
    // FILTER SEARCH ACTIONS
    // =================================================

    const filteredActions = actions.filter(action => {

        const text =
            `${action.label} ${action.keywords}`
                .toLowerCase();


        const words = query

            .trim()

            .toLowerCase()

            .split(/\s+/)

            .filter(Boolean);


        return words.every(
            word => text.includes(word)
        );

    });


    // =================================================
    // CLOSE ON ROUTE CHANGE
    // =================================================

    useEffect(() => {

        setOpen(false);

        setQuery("");

        setActiveIndex(0);

    }, [
        location.pathname,
        location.search,
        role,
    ]);


    // =================================================
    // MODAL MANAGEMENT
    // =================================================

    useEffect(() => {

        const dialog =
            dialogRef.current;


        if (!dialog || !open) {

            return;

        }


        if (!dialog.open) {

            dialog.showModal();

        }


        searchRef.current?.focus();


        return () => {

            if (dialog.open) {

                dialog.close();

            }

        };

    }, [open]);


    // =================================================
    // OPEN SEARCH
    // =================================================

    function openSearch() {

        setQuery("");

        setActiveIndex(0);

        setOpen(true);

    }


    // =================================================
    // CLOSE SEARCH
    // =================================================

    function closeSearch() {

        setOpen(false);


        requestAnimationFrame(() => {

            triggerRef.current?.focus();

        });

    }


    // =================================================
    // SELECT SEARCH ACTION
    // =================================================

    function selectAction(action) {

        if (!action) {

            return;

        }


        setOpen(false);

        setQuery("");

        navigate(action.to);

    }


    // =================================================
    // SEARCH RESULT KEYBOARD NAVIGATION
    // =================================================

    function handleSearchKeyDown(event) {

        if (event.key === "ArrowDown") {

            event.preventDefault();


            setActiveIndex(previous =>

                Math.min(

                    previous + 1,

                    Math.max(
                        filteredActions.length - 1,
                        0
                    )

                )

            );

        } else if (event.key === "ArrowUp") {

            event.preventDefault();


            setActiveIndex(previous =>

                Math.max(
                    previous - 1,
                    0
                )

            );

        } else if (event.key === "Enter") {

            event.preventDefault();


            selectAction(
                filteredActions[activeIndex]
            );

        }

    }


    // =================================================
    // COMPONENT UI
    // =================================================

    return (
        <div className="tn-quick-search">


            {/* PREMIUM NAVBAR SEARCH BAR */}

            <button
                ref={triggerRef}
                type="button"
                className="tqs-trigger"
                aria-label="Open quick navigation search"
                aria-haspopup="dialog"
                aria-expanded={open}
                onClick={openSearch}
            >

                <Search size={20} />


                <span className="tqs-placeholder">

                    {placeholder}

                </span>

            </button>


            {/* PREMIUM SEARCH POPUP */}

            <dialog
                ref={dialogRef}
                className="tqs-dialog"
                aria-labelledby={titleId}
                onCancel={event => {

                    event.preventDefault();

                    closeSearch();

                }}
                onClick={event => {

                    if (
                        event.target ===
                        dialogRef.current
                    ) {

                        closeSearch();

                    }

                }}
            >

                <div className="tqs-content">


                    {/* POPUP HEADING */}

                    <header className="tqs-heading">

                        <h2 id={titleId}>

                            Quick navigation

                        </h2>


                        <button
                            type="button"
                            className="tqs-close"
                            onClick={closeSearch}
                            aria-label="Close search"
                        >

                            <X size={20} />

                        </button>

                    </header>


                    {/* SEARCH INPUT */}

                    <div className="tqs-input-wrapper">

                        <Search size={22} />


                        <input
                            ref={searchRef}
                            type="search"
                            value={query}
                            placeholder="Search pages and actions..."
                            autoComplete="off"
                            aria-label="Search available actions"
                            onChange={event => {

                                setQuery(
                                    event.target.value
                                );

                                setActiveIndex(0);

                            }}
                            onKeyDown={handleSearchKeyDown}
                        />


                        <kbd>Esc</kbd>

                    </div>


                    {/* SEARCH RESULTS */}

                    <div className="tqs-results">

                        {filteredActions.length > 0 ? (

                            filteredActions.map(
                                (action, index) => {

                                    const Icon =
                                        action.icon;


                                    return (
                                        <button
                                            key={action.to}
                                            type="button"

                                            className={
                                                "tqs-action" +
                                                (
                                                    index === activeIndex

                                                        ? " tqs-action-active"

                                                        : ""
                                                )
                                            }

                                            onClick={() =>
                                                selectAction(action)
                                            }

                                            onMouseEnter={() =>
                                                setActiveIndex(index)
                                            }

                                            onFocus={() =>
                                                setActiveIndex(index)
                                            }
                                        >

                                            <span className="tqs-action-icon">

                                                <Icon size={19} />

                                            </span>


                                            <span className="tqs-action-label">

                                                {action.label}

                                            </span>


                                            <CornerDownLeft
                                                size={17}
                                                className="tqs-enter-icon"
                                            />

                                        </button>
                                    );

                                }
                            )

                        ) : (

                            <div className="tqs-empty">

                                <Search size={30} />


                                <h3>

                                    No matching pages

                                </h3>


                                <p>

                                    Try a different search.

                                </p>

                            </div>

                        )}

                    </div>


                    {/* KEYBOARD NAVIGATION */}

                    <footer className="tqs-footer">

                        <span>

                            <ArrowUp size={13} />

                            <ArrowDown size={13} />

                            Navigate

                        </span>


                        <span>

                            <CornerDownLeft size={13} />

                            Open

                        </span>


                        <span>

                            <kbd>Esc</kbd>

                            Close

                        </span>

                    </footer>

                </div>

            </dialog>

        </div>
    );

}