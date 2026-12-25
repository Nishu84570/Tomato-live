import {
    Outlet,
    Navigate,
    Link,
} from "react-router-dom";

import {
    LoaderCircle,
    Headphones,
    Package,
    LayoutDashboard,
    ChefHat,
    Bike,
} from "lucide-react";

import { useAuth } from "../../context/AuthContext";

import SiteHeader, { Brand } from "./SiteHeader";

import "../../styles/layout/SiteLayout.css";

export const ROLE_HOME_ROUTES = {
    CUSTOMER: "/workspace",

    ADMIN: "/admin",

    RESTAURANT: "/restaurant",

    RIDER: "/rider",
};

const ROLE_FOOTER_LINKS = {
    CUSTOMER: [
        {
            label: "My orders",
            to: "/orders",
            icon: Package,
        },
        {
            label: "Customer support",
            to: "/support",
            icon: Headphones,
        },
    ],

    ADMIN: [
        {
            label: "Operations",
            to: "/admin",
            icon: LayoutDashboard,
        },
    ],

    RESTAURANT: [
        {
            label: "Kitchen workspace",
            to: "/restaurant",
            icon: ChefHat,
        },
    ],

    RIDER: [
        {
            label: "Delivery workspace",
            to: "/rider",
            icon: Bike,
        },
    ],
};

export function ApplicationLoading() {
    return (
        <div
            className="tomato-application-loading"
            role="status"
            aria-live="polite"
        >
            <div className="tomato-loading-symbol">
                <LoaderCircle size={30} />
            </div>

            <strong>Loading Tomato AI</strong>
        </div>
    );
}

export function ProtectedRoute({
    roles,
    children,
}) {
    const { user, loading } = useAuth();

    if (loading) {
        return <ApplicationLoading />;
    }

    if (!user) {
        return (
            <Navigate
                to="/login"
                replace
            />
        );
    }

    if (
        roles &&
        !roles.includes(user.role)
    ) {
        return (
            <Navigate
                to={
                    ROLE_HOME_ROUTES[user.role] || "/"
                }
                replace
            />
        );
    }

    return children;
}

function SiteFooter() {
    const { user } = useAuth();

    const links =
        ROLE_FOOTER_LINKS[user?.role] || [];

    return (
        <footer className="tomato-site-footer">
            <div className="tomato-footer-inner">
                <div className="tomato-footer-brand">
                    <Brand />

                    <span>
                        AI-powered food ordering and delivery.
                    </span>
                </div>

                {links.length > 0 && (
                    <nav
                        className="tomato-footer-links"
                        aria-label="Footer navigation"
                    >
                        {links.map((item) => {
                            const Icon = item.icon;

                            return (
                                <Link
                                    key={item.to}
                                    to={item.to}
                                >
                                    <Icon size={15} />

                                    {item.label}
                                </Link>
                            );
                        })}
                    </nav>
                )}

                <div className="tomato-footer-copyright">
                    © {new Date().getFullYear()} Tomato AI
                </div>
            </div>
        </footer>
    );
}

export default function SiteLayout() {
    return (
        <div className="tomato-site-shell">
            <SiteHeader />

            <div className="tomato-site-content">
                <Outlet />
            </div>

            <SiteFooter />
        </div>
    );
}