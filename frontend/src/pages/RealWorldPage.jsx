import {
    useEffect,
    useRef,
    useState,
} from "react";

import { useSearchParams } from "react-router-dom";

import {
    ChefHat,
    ShoppingBag,
    CreditCard,
    ShieldCheck,
    MapPin,
    Utensils,
    RefreshCw,
} from "lucide-react";

import api from "../api/client";

import { useAuth } from "../context/AuthContext";

import SiteHeader from "../components/layout/SiteHeader";

import {
    validateCheckout,
    openTestCheckout,
} from "../api/realCheckout";

import RealPartnerWorkspace from "../components/RealPartnerWorkspace";
import "../styles/pages/RealWorldPage.css";

const PAGE_SIZE = 20;

const EMPTY_ADDRESS = {
    line: "",
    city: "",
    pincode: ""
};

const deliveryFieldStyle = {
    width: "100%",
    boxSizing: "border-box",
    background: "transparent",
    color: "inherit",
    border: "1px solid #8792a766",
    borderRadius: 10,
    padding: "10px 12px",
    font: "inherit",
};

const money = paise =>
    new Intl.NumberFormat("en-IN", {
        style: "currency",
        currency: "INR",
    }).format(paise / 100);

function readStore(key, fallback) {

    try {
        return JSON.parse(sessionStorage.getItem(key)) ?? fallback;
    } catch {
        return fallback;
    }
}

function writeStore(key, value) {

    try {

        if (value === null) {
            sessionStorage.removeItem(key);
        } else {
            sessionStorage.setItem(key, JSON.stringify(value));
        }

    } catch {
        // Current-page state remains available.
    }
}

function errorText(error) {

    switch (error?.response?.status) {

        case 403:
            return "Real World access or email verification required.";

        case 409:
            return "Order or payment requires review. Check your orders before retrying.";

        case 429:
            return "Please wait a few seconds before retrying.";

        case 503:
            return "Test commerce or the payment gateway is currently unavailable.";

        default:
            return error?.response
                ? "Request failed (HTTP " + error.response.status + "). Please try again."
                : error?.message || "Unable to connect.";
    }
}

function useList(path, field, refresh) {

    const [result, setResult] = useState({
        path: null,
        refresh: null,
        items: [],
        error: "",
    });

    useEffect(() => {

        if (!path) return;

        const controller = new AbortController();

        api.get(path, {
            signal: controller.signal,
        }).then(({ data }) => {

            if (controller.signal.aborted) return;

            const items = Array.isArray(data)
                ? data
                : data?.[field] ?? data?.items ?? data?.content;

            if (!Array.isArray(items)) {
                throw new Error("Unexpected catalogue response.");
            }

            setResult({
                path,
                refresh,
                items,
                error: "",
            });

        }).catch(error => {

            if (controller.signal.aborted) return;

            setResult({
                path,
                refresh,
                items: [],
                error: errorText(error),
            });
        });

        return () => controller.abort();

    }, [path, field, refresh]);

    const loading = Boolean(path) && (
        result.path !== path ||
        result.refresh !== refresh
    );

    return {
        items: loading || !path ? [] : result.items,
        error: loading || !path ? "" : result.error,
        loading,
    };
}

function FoodPicture({ food }) {

    const [failed, setFailed] = useState(false);

    const name = food.name.toLowerCase();

    const photo = {
        "margherita pizza": "margherita.jpg",
        "classic burger": "cheese-burger.jpg",
        "veg fried rice": "fried-rice.jpg",
    }[name];

    return (
        <div className="rw-food-picture">
            {photo && !failed ? (
                <img
                    src={`/food/${photo}`}
                    alt={`Illustrative ${food.name} photo`}
                    loading="lazy"
                    decoding="async"
                    onError={() => setFailed(true)}
                />
            ) : (
                <Utensils size={42} />
            )}
        </div>
    );
}

function Commerce({ user }) {

    const [params, setParams] = useSearchParams();

    const requestedView = params.get("view");

    const view = ["orders", "account", "partner"].includes(requestedView)
        ? requestedView
        : "discover";

    const [refresh, setRefresh] = useState(0);

    const [restaurantPage, setRestaurantPage] = useState(0);
    const [orderPage, setOrderPage] = useState(0);

    const [restaurantId, setRestaurantId] = useState(null);

    const [cart, setCart] = useState([]);

    const [deliveryAddress, setDeliveryAddress] =
        useState(EMPTY_ADDRESS);

    const addressReady =
        deliveryAddress.line.trim().length >= 5 &&
        deliveryAddress.city.trim().length >= 2 &&
        /^[1-9][0-9]{5}$/.test(
            deliveryAddress.pincode.trim()
        );

    const [busy, setBusy] = useState(false);

    const [error, setError] = useState("");
    const [notice, setNotice] = useState("");

    const proofKey = `tomato:real:test:proofs:${user.id}`;
    const draftKey = `tomato:real:test:draft:${user.id}`;

    const [proofs, setProofs] = useState(
        () => readStore(proofKey, {})
    );

    const proofRef = useRef(proofs);
    const draftRef = useRef(readStore(draftKey, null));

    const modalRef = useRef(null);
    const activeRef = useRef(true);
    const busyRef = useRef(false);

    useEffect(() => {

        activeRef.current = true;

        return () => {

            activeRef.current = false;

            try {
                modalRef.current?.close();
            } catch {
                // Checkout may already be closed.
            }
        };

    }, []);

    const restaurants = useList(
        view === "discover"
            ? `/real/catalog/restaurants?limit=${PAGE_SIZE}&offset=${restaurantPage * PAGE_SIZE}`
            : null,
        "restaurants",
        refresh
    );

    const selectedRestaurant =
        restaurants.items.find(r => r.id === restaurantId)
        || restaurants.items[0];

    const menu = useList(
        view === "discover" && selectedRestaurant
            ? `/real/catalog/restaurants/${selectedRestaurant.id}/menu?limit=20&offset=0`
            : null,
        "menu",
        refresh
    );

    const orders = useList(
        view === "orders"
            ? `/real/orders?limit=${PAGE_SIZE}&offset=${orderPage * PAGE_SIZE}`
            : null,
        "orders",
        refresh
    );

    const total = cart.reduce(
        (sum, item) => sum + item.pricePaise * item.quantity,
        0
    );

    const count = cart.reduce(
        (sum, item) => sum + item.quantity,
        0
    );

    function navigate(nextView) {

        setError("");
        setNotice("");
        setParams({ view: nextView });
    }

    function saveProof(orderId, proof) {

        const next = { ...proofRef.current };

        if (proof) {
            next[orderId] = proof;
        } else {
            delete next[orderId];
        }

        proofRef.current = next;

        writeStore(proofKey, next);

        if (activeRef.current) {
            setProofs(next);
        }
    }

    async function run(action) {

        if (busyRef.current) return;

        busyRef.current = true;

        setBusy(true);
        setError("");
        setNotice("");

        try {

            await action();

        } catch (err) {

            if (activeRef.current) {
                setError(errorText(err));
            }

        } finally {

            busyRef.current = false;

            if (activeRef.current) {
                setBusy(false);
            }
        }
    }

    function addFood(food) {

        if (busyRef.current || !selectedRestaurant) return;

        if (
            cart.length &&
            cart[0].restaurantId !== selectedRestaurant.id
        ) {

            setError(
                "Your cart contains food from another restaurant. Clear it first."
            );

            return;
        }

        const existing = cart.find(item => item.id === food.id);

        if (existing?.quantity >= 20) return;
        if (!existing && cart.length >= 20) return;

        setError("");

        setCart(current => {

            if (existing) {

                return current.map(item =>
                    item.id === food.id
                        ? { ...item, quantity: item.quantity + 1 }
                        : item
                );
            }

            return [
                ...current,
                {
                    ...food,
                    restaurantId: selectedRestaurant.id,
                    restaurantName: selectedRestaurant.name,
                    quantity: 1,
                },
            ];
        });
    }

    function adjust(id, difference) {

        if (busyRef.current) return;

        setCart(current => current
            .map(item => item.id === id
                ? {
                    ...item,
                    quantity: Math.min(20, item.quantity + difference),
                }
                : item
            )
            .filter(item => item.quantity > 0)
        );
    }

    function createOrder() {

        return run(async () => {

            if (!cart.length || total > 1000000) {
                throw new Error("Invalid cart total.");
            }

            if (!addressReady) {
                throw new Error(
                    "Enter a complete demo delivery address."
                );
            }

            const request = {
                restaurantId: cart[0].restaurantId,
                deliveryAddress: {
                    line: deliveryAddress.line.trim(),
                    city: deliveryAddress.city.trim(),
                    pincode: deliveryAddress.pincode.trim(),
                },
                items: cart.map(item => ({
                    menuItemId: item.id,
                    quantity: item.quantity,
                })).sort((a, b) =>
                    a.menuItemId.localeCompare(b.menuItemId)
                ),
            };

            const digest = await crypto.subtle.digest(
                "SHA-256",
                new TextEncoder().encode(JSON.stringify(request))
            );

            const fingerprint = Array.from(
                new Uint8Array(digest),
                byte => byte.toString(16).padStart(2, "0")
            ).join("");

            let draft = draftRef.current;

            if (!draft || draft.fingerprint !== fingerprint) {

                draft = {
                    fingerprint,
                    key: crypto.randomUUID(),
                };

                draftRef.current = draft;

                writeStore(draftKey, draft);
            }

            const { data } = await api.post(
                "/real/orders",
                request,
                {
                    headers: {
                        "Idempotency-Key": draft.key,
                    },
                }
            );

            if (!data?.id || data.environment !== "TEST") {
                throw new Error("Unexpected test order response.");
            }

            draftRef.current = null;

            writeStore(draftKey, null);

            if (!activeRef.current) return;

            setCart([]);
            setDeliveryAddress(EMPTY_ADDRESS);
            setOrderPage(0);
            setRefresh(value => value + 1);
            setParams({ view: "orders" });

            setNotice(
                "Checkout ready. Your order is placed only after verified test payment."
            );
        });
    }

    async function verifyPayment(order, proof) {

        try {

            const { data } = await api.post(
                `/real/payments/razorpay/orders/${order.id}/verify`,
                proof
            );

            if (
                data?.testMode !== true ||
                data.orderId !== order.id ||
                !["VERIFIED", "TEST_PAYMENT_VERIFIED"].includes(data.status)
            ) {
                throw new Error("Payment has not been verified.");
            }

            saveProof(order.id, null);

            if (activeRef.current) {

                setNotice(
                    order.fulfillmentStatus === "AWAITING_PAYMENT"
                        ? "Test payment verified. Order placed successfully!"
                        : "Test payment verified successfully."
                );

                setRefresh(value => value + 1);
            }

        } catch {

            if (activeRef.current) {

                setError(
                    "Payment confirmation is pending. Do not pay again. Use Retry verification."
                );
            }
        }
    }

    function pay(order) {

        return run(async () => {

            if (
                order.environment !== "TEST" ||
                order.status !== "PAYMENT_PENDING"
            ) {
                return;
            }

            const existingProof = proofRef.current[order.id];

            if (existingProof) {

                await verifyPayment(order, existingProof);

                return;
            }

            const { data } = await api.post(
                `/real/payments/razorpay/orders/${order.id}/checkout`
            );

            if (
                data?.testMode === true &&
                data.orderId === order.id &&
                data.status === "VERIFIED"
            ) {

                if (activeRef.current) {
                    setRefresh(value => value + 1);
                }

                return;
            }

            const checkout = validateCheckout(data, order);

            if (!activeRef.current) return;

            const proof = await openTestCheckout(
                checkout,
                value => saveProof(order.id, value),
                instance => { modalRef.current = instance; },
                () => activeRef.current
            );

            modalRef.current = null;

            if (!activeRef.current) return;

            if (!proof) {

                setNotice(
                    "Checkout closed. If you attempted payment, check its status before paying again."
                );

                return;
            }

            await verifyPayment(order, proof);
        });
    }

    function pager(page, setPage, items) {

        if (!page && items.length < PAGE_SIZE) return null;

        return (
            <div className="rw-pager">
                <button
                    disabled={busy || page === 0}
                    onClick={() => setPage(page - 1)}
                >
                    Previous
                </button>

                <span>Page {page + 1}</span>

                <button
                    disabled={busy || items.length < PAGE_SIZE}
                    onClick={() => setPage(page + 1)}
                >
                    Next
                </button>
            </div>
        );
    }

    return (
        <main className="rw-page">

            <div className="rw-toolbar">

                <div>
                    <h1>
                        {view === "orders"
                            ? "My orders"
                            : view === "account"
                                ? "My account"
                                : view === "partner" ? "Restaurant partner" : "Explore restaurants"}
                    </h1>

                    <span className="rw-test-note">
                        <ShieldCheck size={15} />
                        Sandbox only - no real charge or delivery
                    </span>
                </div>

                <div className="rw-nav">

                    <button
                        className={view === "discover" ? "active" : ""}
                        disabled={busy}
                        onClick={() => navigate("discover")}
                    >
                        <ChefHat size={18} />
                        Restaurants
                    </button>

                    <button
                        className={view === "orders" ? "active" : ""}
                        disabled={busy}
                        onClick={() => navigate("orders")}
                    >
                        <ShoppingBag size={18} />
                        Orders
                    </button>

                    <button
                        className={view === "partner" ? "active" : ""}
                        disabled={busy}
                        onClick={() => navigate("partner")}
                    >
                        <ChefHat size={18}/> Partner
                    </button>

                    <button
                        disabled={busy}
                        aria-label="Refresh"
                        title="Refresh"
                        onClick={() => setRefresh(value => value + 1)}
                    >
                        <RefreshCw size={17} />
                    </button>
                </div>

            </div>

            {error && (
                <div className="rw-feedback rw-error" role="alert">
                    {error}
                </div>
            )}

            {notice && (
                <div className="rw-feedback rw-notice" role="status">
                    {notice}
                </div>
            )}

            {view === "discover" && (
                <div className="rw-layout">

                    <section>

                        {restaurants.loading && <p>Loading restaurants...</p>}

                        {restaurants.error && (
                            <p className="rw-error">{restaurants.error}</p>
                        )}

                        {!restaurants.loading &&
                            !restaurants.error &&
                            !restaurants.items.length && (
                                <p>No test restaurants available.</p>
                            )}

                        <div className="rw-restaurants">

                            {restaurants.items.map(restaurant => (
                                <button
                                    key={restaurant.id}
                                    disabled={busy}
                                    className={`rw-restaurant ${
                                        selectedRestaurant?.id === restaurant.id
                                            ? "selected"
                                            : ""
                                    }`}
                                    onClick={() => setRestaurantId(restaurant.id)}
                                >
                                    <ChefHat size={27} />

                                    <strong>{restaurant.name}</strong>

                                    <span>
                                        <MapPin size={14} />
                                        {restaurant.city}
                                    </span>
                                </button>
                            ))}
                        </div>

                        {pager(
                            restaurantPage,
                            setRestaurantPage,
                            restaurants.items
                        )}

                        {selectedRestaurant && (
                            <>
                                <div className="rw-menu-heading">

                                    <h2>{selectedRestaurant.name}</h2>

                                    <p>{selectedRestaurant.description}</p>

                                </div>

                                {menu.loading && <p>Loading menu...</p>}

                                {menu.error && (
                                    <p className="rw-error">{menu.error}</p>
                                )}

                                {!menu.loading &&
                                    !menu.error &&
                                    !menu.items.length && (
                                        <p>Menu is currently unavailable.</p>
                                    )}

                                <div className="rw-food-grid">

                                    {menu.items.map(food => (
                                        <article
                                            className="rw-food-card"
                                            key={food.id}
                                        >
                                            <FoodPicture food={food} />

                                            <div className="rw-food-content">

                                                <h3>{food.name}</h3>

                                                <p>{food.description}</p>

                                                <div className="rw-food-bottom">

                                                    <strong>
                                                        {money(food.pricePaise)}
                                                    </strong>

                                                    <button
                                                        className="rw-primary"
                                                        disabled={busy}
                                                        onClick={() => addFood(food)}
                                                    >
                                                        Add +
                                                    </button>

                                                </div>
                                            </div>
                                        </article>
                                    ))}
                                </div>
                            </>
                        )}
                    </section>

                    <aside className="rw-cart">

                        <div className="rw-cart-heading">
                            <h2>
                                <ShoppingBag size={22} />
                                Your cart
                            </h2>

                            <span>{count} items</span>
                        </div>

                        {!cart.length ? (
                            <div className="rw-empty">
                                <ShoppingBag size={38} />
                                <h3>Your cart is empty</h3>
                                <p>Add food from a test restaurant.</p>
                            </div>
                        ) : (
                            <>
                                <p className="rw-muted">
                                    {cart[0].restaurantName}
                                </p>

                                {cart.map(item => (
                                    <div className="rw-cart-item" key={item.id}>

                                        <div>
                                            <strong>{item.name}</strong>
                                            <p>
                                                {money(item.pricePaise * item.quantity)}
                                            </p>
                                        </div>

                                        <div className="rw-quantity">

                                            <button
                                                aria-label={`Remove one ${item.name}`}
                                                disabled={busy}
                                                onClick={() => adjust(item.id, -1)}
                                            >
                                                -
                                            </button>

                                            <span>{item.quantity}</span>

                                            <button
                                                aria-label={`Add one ${item.name}`}
                                                disabled={busy || item.quantity >= 20}
                                                onClick={() => adjust(item.id, 1)}
                                            >
                                                +
                                            </button>

                                        </div>
                                    </div>
                                ))}

                                <section style={{
                                    display: "grid",
                                    gap: 10,
                                    marginTop: 14
                                }}>
                                    <h3 style={{
                                        display: "flex",
                                        gap: 8,
                                        alignItems: "center",
                                        margin: 0
                                    }}>
                                        <MapPin size={18} />
                                        Delivery address
                                    </h3>

                                    <p className="rw-muted">
                                        Use a demo address only.
                                        No physical delivery.
                                    </p>

                                    {[
                                        ["line", "House / street", "Demo house, street, area", 300],
                                        ["city", "City", "Demo city", 100],
                                        ["pincode", "PIN code", "250001", 6]
                                    ].map(([field, label, placeholder, length]) => (
                                        <label
                                            key={field}
                                            style={{
                                                display: "grid",
                                                gap: 5
                                            }}
                                        >
                                            <span>{label}</span>
                                            <input
                                                style={deliveryFieldStyle}
                                                value={deliveryAddress[field]}
                                                placeholder={placeholder}
                                                maxLength={length}
                                                disabled={busy}
                                                autoComplete="off"
                                                inputMode={
                                                    field === "pincode"
                                                        ? "numeric"
                                                        : "text"
                                                }
                                                onChange={event =>
                                                    setDeliveryAddress(previous => ({
                                                        ...previous,
                                                        [field]: field === "pincode"
                                                            ? event.target.value.replace(/[^0-9]/g, "")
                                                            : event.target.value
                                                    }))
                                                }
                                            />
                                        </label>
                                    ))}
                                </section>

                                <div className="rw-total">
                                    <span>Estimated total</span>
                                    <strong>{money(total)}</strong>
                                </div>

                                <button
                                    className="rw-primary rw-full"
                                    disabled={busy || total > 1000000 || !addressReady}
                                    onClick={createOrder}
                                >
                                    {busy ? "Processing..." : "Continue to checkout"}
                                </button>

                                <button
                                    className="rw-clear"
                                    disabled={busy}
                                    onClick={() => setCart([])}
                                >
                                    Clear cart
                                </button>
                            </>
                        )}

                    </aside>
                </div>
            )}

            {view === "orders" && (
                <section className="rw-orders">

                    {orders.loading && <p>Loading orders...</p>}

                    {orders.error && (
                        <p className="rw-error">{orders.error}</p>
                    )}

                    {!orders.loading &&
                        !orders.error &&
                        !orders.items.length && (
                            <div className="rw-empty rw-order-card">
                                <ShoppingBag size={40} />
                                <h3>No orders yet</h3>
                                <button
                                    className="rw-primary"
                                    onClick={() => navigate("discover")}
                                >
                                    Explore restaurants
                                </button>
                            </div>
                        )}

                    {orders.items.map(order => {

                        const verified =
                            order.status === "TEST_PAYMENT_VERIFIED";

                        const pending =
                            order.status === "PAYMENT_PENDING";

                        const fulfillmentLabel = ({
                            PLACED: "Order placed",
                            ACCEPTED: "Restaurant accepted",
                            PREPARING: "Preparing food",
                            READY_FOR_PICKUP: "Ready for pickup",
                            REJECTION_REQUESTED: "Refund review required"
                        })[order.fulfillmentStatus];

                        const placed = Boolean(fulfillmentLabel);

                        const delivery = order.deliveryAddress;

                        return (
                            <article
                                className="rw-order-card"
                                key={order.id}
                            >

                                <div>

                                    <span className={`rw-status ${
                                        verified ? "verified" : "pending"
                                    }`}>
                                        {placed
                                            ? fulfillmentLabel
                                            : verified
                                                ? "Test payment verified (legacy)"
                                                : pending
                                                    ? "Payment pending"
                                                    : order.status}
                                    </span>

                                    <h3>Order #{order.id.slice(0, 8).toUpperCase()}</h3>

                                    <p className="rw-muted">
                                        {new Date(order.createdAt).toLocaleString("en-IN")}
                                    </p>

                                    {delivery && (
                                        <p className="rw-muted">
                                            <MapPin size={14} />
                                            {delivery.line}, {delivery.city} {delivery.pincode}
                                        </p>
                                    )}

                                    {placed && (
                                        <p className="rw-muted">
                                            Placed after secure test payment
                                        </p>
                                    )}

                                </div>

                                <div className="rw-order-action">

                                    <strong>{money(order.totalPaise)}</strong>

                                    {pending && order.environment === "TEST" && (
                                        <button
                                            className="rw-primary"
                                            disabled={busy}
                                            onClick={() => pay(order)}
                                        >
                                            <CreditCard size={18} />
                                            {busy
                                                ? "Processing..."
                                                : proofs[order.id]
                                                    ? "Retry verification"
                                                    : "Pay in Test Mode"}
                                        </button>
                                    )}

                                    {verified && (
                                        <span className="rw-paid">
                                            <ShieldCheck size={17} />
                                            Verified securely
                                        </span>
                                    )}
                                </div>

                            </article>
                        );
                    })}

                    {pager(orderPage, setOrderPage, orders.items)}

                </section>
            )}

            {view === "partner" && (
                <RealPartnerWorkspace refreshKey={refresh}/>
            )}

            {view === "account" && (
                <section className="rw-order-card">

                    <div>
                        <h2>{user.name || "My profile"}</h2>
                        <p>{user.email}</p>
                    </div>

                    <span className="rw-paid">
                        <ShieldCheck size={18} />
                        Real World account
                    </span>

                </section>
            )}

        </main>
    );
}

export default function RealWorldPage() {

    const { user } = useAuth();

    return (
        <>
            <SiteHeader />
            {user?.id && (
                <Commerce
                    key={user.id}
                    user={user}
                />
            )}
        </>
    );
}
