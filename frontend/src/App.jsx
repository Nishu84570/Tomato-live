import { lazy as lazyCartPage, Suspense as CartSuspense } from "react";
import { useLocation } from "react-router-dom";
import {
    lazy as lazyTomatoRoute,
    Suspense as TomatoRouteSuspense
} from "react";

import {
    ApplicationLoading as TomatoRouteLoading
} from "./components/layout/SiteLayout";

import { lazy, Suspense } from "react";
import {
    BrowserRouter,
    Navigate,
    Route,
    Routes,
} from "react-router-dom";

import {
    AuthProvider,
    useAuth,
} from "./context/AuthContext";

import {
    CartProvider,
} from "./context/CartContext";

import SiteLayout, {
    ProtectedRoute,
} from "./components/layout/SiteLayout";


// ==========================================
// CUSTOMER PAGES
// ==========================================

import AuthPage from "./pages/AuthPage";
import HomePage from "./pages/HomePage";
import CheckoutPage from "./pages/CheckoutPage";
const OrdersPage = lazyTomatoRoute(() => import("./pages/OrdersPage"));
const TrackingPage = lazyTomatoRoute(() => import("./pages/TrackingPage"));
const WalletPage = lazyTomatoRoute(() => import("./pages/WalletPage"));
const ArenaPage = lazyTomatoRoute(() => import("./pages/ArenaPage"));
const SupportPage = lazyTomatoRoute(() => import("./pages/SupportPage"));
const WorkspacePage = lazyTomatoRoute(() => import("./pages/WorkspacePage"));



// ==========================================
// STAFF DASHBOARDS
// ==========================================

const AdminDashboard = lazyTomatoRoute(() => import("./pages/AdminDashboard"));

const RestaurantDashboard = lazyTomatoRoute(() => import("./pages/RestaurantDashboard"));

const RiderDashboard = lazyTomatoRoute(() => import("./pages/RiderDashboard"));


// ==========================================
// GLOBAL STYLES
// ==========================================

import "./styles/index.css";
import "./styles/FoodTheme.css";


// ==========================================
// CUSTOMER ROUTE PROTECTION
// ==========================================

function CustomerRoute({ children }) {

    return (

        <ProtectedRoute roles={["CUSTOMER"]}>

            {children}

        </ProtectedRoute>
    );
}


// ==========================================
// APPLICATION ROUTES
// ==========================================


const CartPage = lazyCartPage(() => import("./pages/CartPage"));

function CustomerOrdersRoute() {
    const location = useLocation();

    if (new URLSearchParams(location.search).get("tab") === "cart") {
        return <Navigate to="/cart" replace />;
    }

    return <OrdersPage />;
}

function AppRoutes() {

    const { user } = useAuth();



    return (

        <CartProvider key={user?.id || "guest"}>



            <Routes>

                {/* AUTHENTICATION */}

                <Route
                    path="/login"
                    element={<AuthPage mode="login" />}
                />

                <Route
                    path="/register"
                    element={<AuthPage mode="register" />}
                />


                {/* SHARED APPLICATION LAYOUT */}

                <Route element={<SiteLayout />}>


                    {/* FOOD DISCOVERY */}

                    <Route
                        path="/"
                        element={<HomePage />}
                    />


                    {/* CHECKOUT */}

                    <Route
                        path="/checkout"
                        element={
                            <CustomerRoute>

                                <CheckoutPage />

                            </CustomerRoute>
                        }
                    />


                    {/* ORDERS AND SHOPPING CART */}

                    <Route
                        path="/orders"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><CustomerOrdersRoute /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />


                                        <Route
                        path="/cart"
                        element={
                            <CustomerRoute>
                                <CartSuspense fallback={<div role="status">Loading cart...</div>}>
                                    <CartPage />
                                </CartSuspense>
                            </CustomerRoute>
                        }
                    />

                    {/* LIVE TRACKING */}

                    <Route
                        path="/tracking"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><TrackingPage /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />

                    <Route
                        path="/orders/:id/track"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><TrackingPage /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />


                    {/* VIRTUAL WALLET */}

                    <Route
                        path="/wallet"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><WalletPage /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />


                    {/* DAILY CHALLENGES */}

                    <Route
                        path="/arena"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><ArenaPage /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />


                    {/* AI SUPPORT */}

                    <Route
                        path="/support"
                        element={
                            <CustomerRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><SupportPage /></TomatoRouteSuspense>

                            </CustomerRoute>
                        }
                    />


                    {/* MY ACCOUNT */}

                    <Route
                        path="/workspace"
                        element={
                            <ProtectedRoute>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><WorkspacePage /></TomatoRouteSuspense>

                            </ProtectedRoute>
                        }
                    />


                    {/* ADMIN MANAGEMENT DASHBOARD */}

                    <Route
                        path="/admin"
                        element={
                            <ProtectedRoute roles={["ADMIN"]}>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><AdminDashboard /></TomatoRouteSuspense>

                            </ProtectedRoute>
                        }
                    />


                    {/* RESTAURANT DASHBOARD */}

                    <Route
                        path="/restaurant"
                        element={
                            <ProtectedRoute roles={["RESTAURANT"]}>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><RestaurantDashboard /></TomatoRouteSuspense>

                            </ProtectedRoute>
                        }
                    />


                    {/* RIDER DASHBOARD */}

                    <Route
                        path="/rider"
                        element={
                            <ProtectedRoute roles={["RIDER"]}>

                                <TomatoRouteSuspense fallback={<TomatoRouteLoading />}><RiderDashboard /></TomatoRouteSuspense>

                            </ProtectedRoute>
                        }
                    />

                </Route>


                {/* UNKNOWN ROUTES */}

                <Route
                    path="*"
                    element={
                        <Navigate
                            to="/"
                            replace
                        />
                    }
                />

            </Routes>

        </CartProvider>
    );
}


// ==========================================
// ROOT APPLICATION
// ==========================================

export default function App() {

    return (

        <BrowserRouter>

            <AuthProvider>

                <AppRoutes />

            </AuthProvider>

        </BrowserRouter>
    );
}
