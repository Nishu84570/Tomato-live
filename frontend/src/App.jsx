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
import OrdersPage from "./pages/OrdersPage";
import TrackingPage from "./pages/TrackingPage";
import WalletPage from "./pages/WalletPage";
import ArenaPage from "./pages/ArenaPage";
import SupportPage from "./pages/SupportPage";
import WorkspacePage from "./pages/WorkspacePage";



// ==========================================
// STAFF DASHBOARDS
// ==========================================

import AdminDashboard
    from "./pages/AdminDashboard";

import RestaurantDashboard
    from "./pages/RestaurantDashboard";

import RiderDashboard
    from "./pages/RiderDashboard";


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

                                <OrdersPage />

                            </CustomerRoute>
                        }
                    />


                    {/* LIVE TRACKING */}

                    <Route
                        path="/tracking"
                        element={
                            <CustomerRoute>

                                <TrackingPage />

                            </CustomerRoute>
                        }
                    />

                    <Route
                        path="/orders/:id/track"
                        element={
                            <CustomerRoute>

                                <TrackingPage />

                            </CustomerRoute>
                        }
                    />


                    {/* VIRTUAL WALLET */}

                    <Route
                        path="/wallet"
                        element={
                            <CustomerRoute>

                                <WalletPage />

                            </CustomerRoute>
                        }
                    />


                    {/* DAILY CHALLENGES */}

                    <Route
                        path="/arena"
                        element={
                            <CustomerRoute>

                                <ArenaPage />

                            </CustomerRoute>
                        }
                    />


                    {/* AI SUPPORT */}

                    <Route
                        path="/support"
                        element={
                            <CustomerRoute>

                                <SupportPage />

                            </CustomerRoute>
                        }
                    />


                    {/* MY ACCOUNT */}

                    <Route
                        path="/workspace"
                        element={
                            <ProtectedRoute>

                                <WorkspacePage />

                            </ProtectedRoute>
                        }
                    />


                    {/* ADMIN MANAGEMENT DASHBOARD */}

                    <Route
                        path="/admin"
                        element={
                            <ProtectedRoute roles={["ADMIN"]}>

                                <AdminDashboard />

                            </ProtectedRoute>
                        }
                    />


                    {/* RESTAURANT DASHBOARD */}

                    <Route
                        path="/restaurant"
                        element={
                            <ProtectedRoute roles={["RESTAURANT"]}>

                                <RestaurantDashboard />

                            </ProtectedRoute>
                        }
                    />


                    {/* RIDER DASHBOARD */}

                    <Route
                        path="/rider"
                        element={
                            <ProtectedRoute roles={["RIDER"]}>

                                <RiderDashboard />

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