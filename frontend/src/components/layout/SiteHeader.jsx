import { ShoppingCart } from "lucide-react";
import { useCart } from "../../context/CartContext";
import {
    useEffect,
    useId,
    useRef,
    useState,
} from "react";

import {
    Link,
    useLocation,
    useNavigate,
} from "react-router-dom";

import {
    ChefHat,
    ShoppingBag,
    Wallet,
    MapPin,
    Sparkles,
    Headphones,
    UserRound,
    LogOut,
    LayoutDashboard,
    Bike,
    Utensils,
    ChevronDown,
    ChevronRight,
    Sun,
    Moon,
    LogIn,
    UserPlus,
    ShieldCheck,
    Users,
} from "lucide-react";

import {
    useAuth,
} from "../../context/AuthContext";

import {
    useTheme,
} from "../../context/ThemeContext";

import NotificationCenter from "../NotificationCenter";

import NavbarQuickSearch from "./NavbarQuickSearch";

import "../../styles/components/SiteHeader.css";

import "../../styles/components/SiteHeaderPremium.css";


// =====================================================
// BRAND LOGO
// =====================================================

export function Brand({
    onNavigate,
}) {

    return (

        <Link

            to="/"

            className="tomato-brand"

            onClick={onNavigate}

            aria-label="Tomato AI homepage"

        >

            <span className="tomato-brand-symbol">

                <ChefHat

                    size={25}

                    strokeWidth={1.9}

                />

            </span>


            <span className="tomato-brand-name">

                Tomato<span>AI</span>

            </span>

        </Link>

    );
}


// =====================================================
// CUSTOMER NAVIGATION
// =====================================================

const CUSTOMER_LINKS = [

    {
        to: "/workspace",
        label: "My profile",
        icon: UserRound,
        tone: "purple",
    },

    {
        to: "/orders",
        label: "My orders",
        icon: ShoppingBag,
        tone: "blue",
    },

    {
        to: "/tracking",
        label: "Live tracking",
        icon: MapPin,
        tone: "teal",
    },

    {
        to: "/wallet",
        label: "My wallet",
        icon: Wallet,
        tone: "green",
    },

    {
        to: "/arena",
        label: "Daily challenges",
        icon: Sparkles,
        tone: "gold",
    },

];


// =====================================================
// ADMIN NAVIGATION
// =====================================================

const ADMIN_LINKS = [

    {
        to: "/admin",
        label: "Operations",
        icon: LayoutDashboard,
        tone: "purple",
    },

    {
        to: "/admin?tab=restaurants",
        label: "Manage restaurants",
        icon: ChefHat,
        tone: "orange",
    },

    {
        to: "/admin?tab=riders",
        label: "Manage riders",
        icon: Bike,
        tone: "blue",
    },

    {
        to: "/admin?tab=food",
        label: "Manage food",
        icon: Utensils,
        tone: "green",
    },

];


// =====================================================
// RESTAURANT NAVIGATION
// =====================================================

const RESTAURANT_LINKS = [

    {
        to: "/restaurant",
        label: "Kitchen workspace",
        icon: ChefHat,
        tone: "orange",
    },

    {
        to: "/restaurant?view=directory",
        label: "All restaurants",
        icon: Users,
        tone: "blue",
    },

];


// =====================================================
// RIDER NAVIGATION
// =====================================================

const RIDER_LINKS = [

    {
        to: "/rider",
        label: "Delivery workspace",
        icon: Bike,
        tone: "blue",
    },

    {
        to: "/rider?view=directory",
        label: "All riders",
        icon: Users,
        tone: "teal",
    },

];


// =====================================================
// ROLE CONFIGURATION
// =====================================================

const ROLE_LINKS = {

    CUSTOMER: CUSTOMER_LINKS,

    ADMIN: ADMIN_LINKS,

    RESTAURANT: RESTAURANT_LINKS,

    RIDER: RIDER_LINKS,

};


const ROLE_LABELS = {

    CUSTOMER: "Customer",

    ADMIN: "Administrator",

    RESTAURANT: "Restaurant",

    RIDER: "Delivery rider",

};


// =====================================================
// PROFILE INITIALS
// =====================================================

function getInitials(name) {

    if (!name?.trim()) {

        return "U";
    }

    return name

        .trim()

        .split(/\s+/)

        .slice(0, 2)

        .map(part => part[0])

        .join("")

        .toUpperCase();
}


// =====================================================
// ACTIVE ROUTE
// =====================================================

function isActiveRoute(location, target) {

    const [

        pathname,

        search = "",

    ] = target.split("?");


    if (

        pathname === "/tracking" &&

        /^\/orders\/[^/]+\/track$/.test(
            location.pathname
        )

    ) {

        return true;
    }


    if (location.pathname !== pathname) {

        return false;
    }


    const current =
        new URLSearchParams(
            location.search
        );


    const expected =
        new URLSearchParams(search);


    if (pathname === "/real") {
        return (current.get("view") || "discover")
            === (expected.get("view") || "discover");
    }

    if (pathname === "/admin") {

        return (

            (
                current.get("tab") ||
                "operations"
            ) ===

            (
                expected.get("tab") ||
                "operations"
            )

        );
    }


    if (

        pathname === "/restaurant" ||

        pathname === "/rider"

    ) {

        return (

            (
                current.get("view") ||
                "workspace"
            ) ===

            (
                expected.get("view") ||
                "workspace"
            )

        );
    }

    return true;
}


// =====================================================
// PREMIUM ACCOUNT MENU LINK
// =====================================================

function AccountMenuLink({
    item,
    location,
    onNavigate,
}) {

    const Icon = item.icon;


    const active = isActiveRoute(

        location,

        item.to

    );


    return (

        <Link

            to={item.to}

            className={[

                "tn-menu-item",

                `tn-tone-${item.tone || "purple"}`,

                active
                    ? "tn-menu-active"
                    : "",

            ].join(" ")}

            aria-current={

                active

                    ? "page"

                    : undefined

            }

            onClick={onNavigate}

        >

            <span className="tn-menu-icon">

                <Icon

                    size={19}

                    strokeWidth={1.9}

                />

            </span>


            <span className="tn-menu-label">

                {item.label}

            </span>


            <ChevronRight

                size={15}

                className="tn-menu-arrow"

            />

        </Link>

    );
}


// =====================================================
// AI SUPPORT BUTTON
// =====================================================

function NavbarCartButton({ location, onNavigate }) {
    const { cartCount } = useCart();

    const active = location.pathname === "/cart";

    return (
        <Link
            to="/cart"
            className={`tn-ai-support tn-cart-button ${active ? "tn-cart-active" : ""}`}
            aria-label={`Shopping cart, ${cartCount} items`}
            aria-current={active ? "page" : undefined}
            title="My cart"
            onClick={onNavigate}
        >
            <ShoppingCart size={20} strokeWidth={1.9} />

            <span className="tn-cart-label">Cart</span>

            {cartCount > 0 && (
                <span className="tn-cart-badge">
                    {cartCount > 99 ? "99+" : cartCount}
                </span>
            )}
        </Link>
    );
}

function AISupportButton({
    location,
    onNavigate,
}) {

    const active =
        isActiveRoute(
            location,
            "/support"
        );


    return (

        <Link

            to="/support"

            className={[

                "tn-ai-support",

                active
                    ? "tn-ai-support-active"
                    : "",

            ].join(" ")}

            aria-label="AI Support"

            title="AI Support"

            aria-current={

                active

                    ? "page"

                    : undefined

            }

            onClick={onNavigate}

        >

            <span className="tn-ai-support-icon">

                <Headphones

                    size={20}

                    strokeWidth={1.9}

                />

            </span>


            <span className="tn-ai-support-label">

                AI Support

            </span>

        </Link>

    );
}


// =====================================================
// PROFILE AVATAR
// =====================================================

function ProfileAvatar({
    user,
    large = false,
}) {

    const image =

        user?.profilePhoto ||

        user?.photoUrl ||

        user?.avatarUrl ||

        "";


    const [failedImage, setFailedImage] =
        useState("");


    return (

        <span

            className={

                "tn-avatar" +

                (
                    large

                        ? " tn-avatar-large"

                        : ""
                )

            }

        >

            {image && failedImage !== image ? (

                <img

                    src={image}

                    alt=""

                    referrerPolicy="no-referrer"

                    onError={() =>
                        setFailedImage(image)
                    }

                />

            ) : (

                getInitials(user?.name)

            )}

        </span>

    );
}


// =====================================================
// STAFF PROFILE
// =====================================================

function StaffProfile({
    user,
}) {

    return (

        <div className="tn-staff-profile">

            <div>

                <span>
                    Full name
                </span>

                <strong>
                    {user.name || "â€”"}
                </strong>

            </div>


            <div>

                <span>
                    Email
                </span>

                <strong>
                    {user.email || "â€”"}
                </strong>

            </div>


            <div>

                <span>
                    Role
                </span>

                <strong>
                    {ROLE_LABELS[user.role]}
                </strong>

            </div>


            <div>

                <span>
                    Account ID
                </span>

                <strong className="tn-account-id">

                    {user.id}

                </strong>

            </div>

        </div>

    );
}


// =====================================================
// MAIN NAVIGATION HEADER
// =====================================================


export default function SiteHeader() {

    const {

        user,

        logout,

        loading,

    } = useAuth();


    const {

        theme,

        toggleTheme,

        setTheme,

    } = useTheme();


    const navigate =
        useNavigate();

    const location =
        useLocation();

    const menuId =
        useId();

    const profileId =
        useId();

    const dropdownRef =
        useRef(null);

    const triggerRef =
        useRef(null);


    const [menuOpen, setMenuOpen] =
        useState(false);

    const [profileOpen, setProfileOpen] =
        useState(false);


    const customer =
        user?.role === "CUSTOMER";

    const darkTheme =
        theme === "dark";


    const realWorld = false;

    const accountLinks = realWorld
        ? [
            {
                to: "/real?view=account",
                label: "My profile",
                icon: UserRound,
                tone: "purple",
            },
            {
                to: "/real?view=orders",
                label: "My orders",
                icon: ShoppingBag,
                tone: "blue",
            },
            {
                to: "/real",
                label: "Discover restaurants",
                icon: Utensils,
                tone: "orange",
            },
        ]
        : ROLE_LINKS[user?.role] || [];


    // =================================================
    // CLOSE DROPDOWN ON NAVIGATION
    // =================================================

    useEffect(() => {

        setMenuOpen(false);

        setProfileOpen(false);

    }, [

        location.pathname,

        location.search,

        user?.id,

    ]);


    // =================================================
    // CLOSE ON OUTSIDE CLICK AND ESCAPE
    // =================================================

    useEffect(() => {

        if (!menuOpen) {

            return;
        }


        function handleOutsideClick(event) {

            if (

                dropdownRef.current &&

                !dropdownRef.current.contains(
                    event.target
                )

            ) {

                setMenuOpen(false);

                setProfileOpen(false);
            }
        }


        function handleKeyDown(event) {

            if (event.key === "Escape") {

                setMenuOpen(false);

                setProfileOpen(false);

                triggerRef.current?.focus();
            }
        }


        document.addEventListener(

            "pointerdown",

            handleOutsideClick

        );


        document.addEventListener(

            "keydown",

            handleKeyDown

        );


        return () => {

            document.removeEventListener(

                "pointerdown",

                handleOutsideClick

            );


            document.removeEventListener(

                "keydown",

                handleKeyDown

            );
        };

    }, [menuOpen]);


    // =================================================
    // TOGGLE THEME
    // =================================================

    function handleThemeChange() {

        if (typeof toggleTheme === "function") {

            toggleTheme();

        } else if (
            typeof setTheme === "function"
        ) {

            setTheme(

                darkTheme

                    ? "light"

                    : "dark"

            );
        }
    }


    function closeMenu() {

        setMenuOpen(false);

        setProfileOpen(false);
    }


    // =================================================
    // LOGOUT
    // =================================================

    function handleLogout() {

        closeMenu();

        logout();

        navigate(

            "/login",

            {
                replace: true,
            }

        );
    }


    // =================================================
    // NAVIGATION RENDER
    // =================================================

    return (

        <header className="tomato-site-header tn-header">

            <div className="tn-header-inner">


                {/* BRAND */}

                <Brand

                    onNavigate={closeMenu}

                />


                {/* QUICK SEARCH */}

                {!realWorld && (
                    <NavbarQuickSearch role={user?.role} />
                )}


                {/* RIGHT SIDE ACTIONS */}

                <div className="tn-header-actions">




                    {/* THEME TOGGLE */}

                    <button

                        type="button"

                        className="tn-icon-button tn-theme-button"

                        onClick={handleThemeChange}

                        aria-label={

                            darkTheme

                                ? "Switch to light theme"

                                : "Switch to dark theme"

                        }

                        title={

                            darkTheme

                                ? "Light theme"

                                : "Dark theme"

                        }

                    >

                        {darkTheme

                            ? <Sun size={21} />

                            : <Moon size={21} />}

                    </button>


                    {customer && (
                        <NavbarCartButton
                            location={location}
                            onNavigate={closeMenu}
                        />
                    )}

                    {/* AI SUPPORT - OUTSIDE DROPDOWN */}

                    {customer && !realWorld && (
                        <AISupportButton

                            location={location}

                            onNavigate={closeMenu}

                        />

                    )}


                    {/* NOTIFICATION CENTER */}

                    {customer && !realWorld && (
                        <NotificationCenter

                            key={user.id}

                        />

                    )}


                    {/* ACCOUNT DROPDOWN */}

                    {!loading && (

                        <div

                            className="tn-account-dropdown"

                            ref={dropdownRef}

                        >


                            {/* ACCOUNT TRIGGER */}

                            <button

                                ref={triggerRef}

                                type="button"

                                className={

                                    "tn-account-trigger" +

                                    (

                                        menuOpen

                                            ? " tn-account-open"

                                            : ""

                                    )

                                }

                                aria-expanded={menuOpen}

                                aria-controls={menuId}

                                aria-label="Account navigation"

                                onClick={() => {

                                    setMenuOpen(

                                        previous => !previous

                                    );

                                    setProfileOpen(false);
                                }}

                            >

                                {user ? (

                                    <>

                                        <ProfileAvatar

                                            user={user}

                                        />


                                        <div className="tn-trigger-details">

                                            <strong>

                                                {user.name || "My account"}

                                            </strong>


                                            <span>

                                                {ROLE_LABELS[user.role] ||

                                                    "Account"}

                                            </span>

                                        </div>

                                    </>

                                ) : (

                                    <>

                                        <span className="tn-guest-avatar">

                                            <UserRound size={21} />

                                        </span>


                                        <span className="tn-trigger-details">

                                            Account

                                        </span>

                                    </>

                                )}


                                <ChevronDown

                                    size={18}

                                    className="tn-dropdown-chevron"

                                />

                            </button>


                            {/* PREMIUM DROPDOWN PANEL */}

                            {menuOpen && (

                                <div

                                    id={menuId}

                                    className="tn-dropdown-panel"

                                >

                                    {user ? (

                                        <>

                                            <div className="tn-dropdown-profile">

                                                <ProfileAvatar

                                                    user={user}

                                                    large

                                                />


                                                <div className="tn-dropdown-identity">

                                                    <strong>

                                                        {user.name ||

                                                            "My account"}

                                                    </strong>


                                                    <span>

                                                        {user.email}

                                                    </span>


                                                    <div className="tn-role-badge">

                                                        <ShieldCheck size={12} />

                                                        {ROLE_LABELS[user.role]}

                                                    </div>

                                                </div>

                                            </div>


                                            <div className="tn-menu-divider" />


                                            {/* ROLE BASED NAVIGATION */}

                                            <nav

                                                className="tn-menu-links"

                                                aria-label="Account menu"

                                            >

                                                {!customer && (

                                                    <>

                                                        <button

                                                            type="button"

                                                            className="tn-menu-item tn-tone-purple"

                                                            aria-expanded={
                                                                profileOpen
                                                            }

                                                            aria-controls={
                                                                profileId
                                                            }

                                                            onClick={() =>

                                                                setProfileOpen(

                                                                    previous => !previous

                                                                )

                                                            }

                                                        >

                                                            <span className="tn-menu-icon">

                                                                <UserRound size={19} />

                                                            </span>


                                                            <span className="tn-menu-label">

                                                                My profile

                                                            </span>


                                                            <ChevronDown

                                                                size={16}

                                                                className={

                                                                    profileOpen

                                                                        ? "tn-profile-chevron-open"

                                                                        : ""

                                                                }

                                                            />

                                                        </button>


                                                        {profileOpen && (

                                                            <div id={profileId}>

                                                                <StaffProfile

                                                                    user={user}

                                                                />

                                                            </div>

                                                        )}

                                                    </>

                                                )}


                                                {accountLinks.map(item => (

                                                    <AccountMenuLink

                                                        key={item.to}

                                                        item={item}

                                                        location={location}

                                                        onNavigate={closeMenu}

                                                    />

                                                ))}

                                            </nav>


                                            <div className="tn-menu-divider" />


                                            {/* LOGOUT */}

                                            <button

                                                type="button"

                                                className="tn-logout-button"

                                                onClick={handleLogout}

                                            >

                                                <LogOut size={19} />

                                                Logout

                                            </button>

                                        </>

                                    ) : (

                                        <nav

                                            className="tn-menu-links"

                                            aria-label="Authentication"

                                        >

                                            <AccountMenuLink

                                                item={{

                                                    to: "/login",

                                                    label: "Sign in",

                                                    icon: LogIn,

                                                    tone: "blue",

                                                }}

                                                location={location}

                                                onNavigate={closeMenu}

                                            />


                                            <AccountMenuLink

                                                item={{

                                                    to: "/register",

                                                    label: "Create account",

                                                    icon: UserPlus,

                                                    tone: "green",

                                                }}

                                                location={location}

                                                onNavigate={closeMenu}

                                            />

                                        </nav>

                                    )}

                                </div>

                            )}

                        </div>

                    )}

                </div>

            </div>

        </header>

    );
}
