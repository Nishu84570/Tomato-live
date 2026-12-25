import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";

import {
    ArrowLeft,
    ArrowRight,
    Check,
    CheckCircle2,
    CreditCard,
    LoaderCircle,
    MapPin,
    Minus,
    Plus,
    ReceiptText,
    ShoppingBag,
    Smartphone,
    Trash2,
    Wallet,
    X,
} from "lucide-react";

import api, { getApiError } from "../api/client";

import {
    buildCheckoutPayload,
    createCheckoutOrder,
    getCheckoutOrder,
    getWalletBalance,
    payWithWallet,
    cancelCheckoutOrder,
    formatCoins,
} from "../api/checkout";

import { useCart } from "../context/CartContext";

import DeliveryAddressForm
    from "../components/DeliveryAddressForm";

import "../styles/components/PurchaseFlow.css";
import "../styles/components/CheckoutSteps.css";

// ==========================================
// CHECKOUT CONFIGURATION
// ==========================================

const METHODS = [
    { id: "UPI", title: "UPI", Icon: Smartphone },
    { id: "CARD", title: "Credit / Debit Card", Icon: CreditCard },
    { id: "WALLET", title: "Tomato Wallet", Icon: Wallet },
];

const EMPTY_ADDRESS = {
    addressLine: "",
    postalCode: "",
    locality: "",
    city: "",
    state: "",
    country: "India",
};

function coins(value) {
    return `${formatCoins(value ?? 0)} TC`;
}

function errorMessage(error) {
    return error.response
        ? getApiError(error)
        : error.message || "Something went wrong.";
}

// Only restart checkout after a known rejected request.
// Network failures keep the original idempotency key.

function shouldRefreshQuote(exception) {

    const status = exception.response?.status;

    const message = errorMessage(exception);

    if (status === 400 || status === 422) {
        return true;
    }

    if (status !== 409) {
        return false;
    }

    return /insufficient wallet balance|food prices have changed|no available restaurant|pickup route has changed|restaurant availability has changed|food items are currently unavailable/i
        .test(message);
}

async function fetchReceipt(orderId) {

    const response = await api.get(
        `/payments/wallet/checkout/${orderId}`
    );

    return response.data;
}

// ==========================================
// CHECKOUT DIALOG
// ==========================================

function Dialog({
    children,
    onClose,
    busyRef,
}) {

    const ref = useRef(null);

    useEffect(() => {

        const dialog = ref.current;

        if (dialog && !dialog.open) {
            dialog.showModal();
        }

        return () => {
            if (dialog?.open) {
                dialog.close();
            }
        };

    }, []);

    function close() {

        if (!busyRef?.current) {
            onClose?.();
        }
    }

    return (
        <dialog
            ref={ref}
            className="cs-dialog"
            onCancel={event => {
                event.preventDefault();
                close();
            }}
        >

            <button
                type="button"
                className="cs-close"
                aria-label="Close"
                onClick={close}
            >
                <X size={21} />
            </button>

            {children}

        </dialog>
    );
}

// ==========================================
// CHECKOUT STEPS
// ==========================================

function StepIndicator({ step }) {

    return (
        <div className="cs-steps">

            {["Address", "Payment", "Receipt"]
                .map((label, index) => (

                    <div
                        key={label}
                        className={`cs-step ${
                            step === index + 1 ? "active" : ""
                        } ${
                            step > index + 1 ? "done" : ""
                        }`}
                    >

                        <span>
                            {step > index + 1
                                ? <Check size={16} />
                                : index + 1}
                        </span>

                        <small>{label}</small>

                    </div>

                ))}

        </div>
    );
}

// ==========================================
// RECEIPT FIELD
// ==========================================

function ReceiptField({ label, value }) {

    return (
        <>
            <dt>{label}</dt>

            <dd>{value ?? "Not available"}</dd>
        </>
    );
}

// ==========================================
// PAYMENT RECEIPT
// ==========================================

function ReceiptContent({ receipt, onClose }) {

    const {
        order,
        payment,
        address,
        items,
        method,
        simulated,
    } = receipt;

    const refunded =
        payment.payment_status === "REFUNDED";

    const methodName =
        METHODS.find(item => item.id === method)?.title ||
        "Tomato Wallet";

    const fields = [

        ["Order ID", order.id],

        ["Transaction ID", payment.transaction_id],

        [
            "Payment method",
            `${methodName}${method === "WALLET" ? "" : " (simulated)"}`,
        ],

        ["Payment source", "Tomato Wallet"],

        ["Payment status", payment.payment_status],

        ["Paid amount", coins(payment.amount)],

        [
            "Wallet after payment",
            coins(payment.balance_after_payment),
        ],

        [
            "Delivery mode",
            simulated ? "Simulated delivery" : "Normal delivery",
        ],

        [
            "Payment date",
            new Date(payment.paid_at).toLocaleString(
                "en-IN",
                { timeZone: "Asia/Kolkata" }
            ),
        ],
    ];

    if (refunded) {

        fields.push([
            "Refund transaction",
            payment.refund_transaction_id,
        ]);
    }

    return (
        <div className="cs-receipt">

            <div className="cs-success-icon">
                <CheckCircle2 size={48} />
            </div>

            <h2>
                {refunded
                    ? "Payment refunded"
                    : "Payment successful!"}
            </h2>

            <p className="cs-muted">
                {refunded
                    ? "Your payment has been returned."
                    : "Your order payment has been confirmed."}
            </p>

            <strong className="cs-receipt-total">
                {coins(payment.amount)}
            </strong>

            {simulated && (

                <div className="da-demo-note">

                    <MapPin size={20} />

                    <div>

                        <strong>Simulated delivery</strong>

                        <p>
                            Your entered address is saved.
                            Tracking uses a simulated delivery route,
                            not your actual address.
                        </p>

                    </div>

                </div>

            )}

            <section className="cs-panel">

                <h3>
                    <ShoppingBag size={18} />
                    Order summary
                </h3>

                {(items || []).map((item, index) => (

                    <div
                        className="cs-row"
                        key={index}
                    >

                        <span>
                            {item.quantity} × {item.name}
                        </span>

                        <strong>
                            {coins(item.subtotal)}
                        </strong>

                    </div>

                ))}

                <div className="cs-row cs-divider">

                    <strong>Total paid</strong>

                    <strong>{coins(order.total)}</strong>

                </div>

            </section>

            {address && (

                <section className="cs-panel">

                    <h3>

                        <MapPin size={18} />

                        {simulated
                            ? "Requested delivery address"
                            : "Delivery address"}

                    </h3>

                    <p>{address.addressLine}</p>

                    <p className="cs-muted">

                        {address.locality}, {address.city}

                        {", "}{address.state} - {address.postalCode}

                        {" "}{address.country}

                    </p>

                </section>

            )}

            <section className="cs-panel">

                <h3>
                    <ReceiptText size={18} />
                    Payment receipt
                </h3>

                <dl className="cs-receipt-fields">

                    {fields.map(([label, value]) => (

                        <ReceiptField
                            key={label}
                            label={label}
                            value={value}
                        />

                    ))}

                </dl>

            </section>

            <div className="cs-actions">

                {!refunded && order.status !== "CANCELLED" && (

                    <Link
                        className="cs-primary"
                        to={`/orders/${order.id}/track`}
                        onClick={onClose}
                    >
                        Track order
                        <ArrowRight size={16} />
                    </Link>

                )}

                <Link
                    className="cs-secondary"
                    to="/orders"
                    onClick={onClose}
                >
                    My orders
                </Link>

            </div>

        </div>
    );
}

// ==========================================
// EXISTING RECEIPT DIALOG
// ==========================================

export function ReceiptDialog({
    orderId,
    onClose,
}) {

    const [receipt, setReceipt] = useState(null);

    const [error, setError] = useState("");

    useEffect(() => {

        let active = true;

        fetchReceipt(orderId)
            .then(data => {
                if (active) setReceipt(data);
            })
            .catch(exception => {
                if (active) {
                    setError(errorMessage(exception));
                }
            });

        return () => {
            active = false;
        };

    }, [orderId]);

    return (
        <Dialog onClose={onClose}>

            {error ? (

                <div className="cs-error">
                    {error}
                </div>

            ) : receipt ? (

                <ReceiptContent
                    receipt={receipt}
                    onClose={onClose}
                />

            ) : (

                <div className="da-loading" role="status">

                    <LoaderCircle
                        className="da-spinner"
                        size={20}
                    />

                    Loading receipt...

                </div>

            )}

        </Dialog>
    );
}

// ==========================================
// CHECKOUT CONTENT
// ==========================================

function CheckoutContent({
    directItem,
    onClose,
    busyRef,
}) {

    const {
        cart,
        pendingCheckout,
        saveCheckout,
        clearCheckout,
        completeCheckout,
    } = useCart();

    const source =
        pendingCheckout?.source ||
        (directItem ? "DIRECT" : "CART");

    const items =
        pendingCheckout?.checkoutItems ||
        (directItem
            ? [{ ...directItem, quantity: 1 }]
            : cart);

    const [step, setStep] = useState(
        pendingCheckout ? 2 : 1
    );

    const [address, setAddress] = useState(
        pendingCheckout?.address || EMPTY_ADDRESS
    );

    const [location, setLocation] = useState(null);

    const [selection, setSelection] = useState(() =>

        pendingCheckout?.quote
            ? {
                quote: pendingCheckout.quote,

                deliveryLat:
                    pendingCheckout.payload?.delivery_lat,

                deliveryLng:
                    pendingCheckout.payload?.delivery_lng,

                simulated:
                    Boolean(pendingCheckout.simulated),
            }
            : null
    );

    const [method, setMethod] = useState(
        pendingCheckout?.method || "WALLET"
    );

    const [
        acceptedSimulation,
        setAcceptedSimulation,
    ] = useState(
        Boolean(pendingCheckout?.simulated)
    );

    const [wallet, setWallet] = useState(null);

    const [receipt, setReceipt] = useState(null);

    const [busy, setBusy] = useState(false);

    const [error, setError] = useState("");

    const quote =
        pendingCheckout?.quote || selection?.quote;

    const simulated =
        pendingCheckout
            ? Boolean(pendingCheckout.simulated)
            : Boolean(selection?.simulated);

    const total = Number(
        pendingCheckout?.payload?.total ??
        quote?.total ??
        0
    );

    const insufficient =
        wallet !== null &&
        Number(wallet.balance) < total;

    // ======================================
    // LOAD WALLET BALANCE
    // ======================================

    useEffect(() => {

        if (step !== 2) return;

        let active = true;

        getWalletBalance()
            .then(data => {

                if (active) {
                    setWallet(data);
                }
            })
            .catch(exception => {

                if (active) {
                    setError(errorMessage(exception));
                }
            });

        return () => {
            active = false;
        };

    }, [step]);

    // ======================================
    // PROTECT AGAINST REPEATED CLICKS
    // ======================================

    async function perform(operation) {

        if (busyRef.current) return;

        busyRef.current = true;

        setBusy(true);

        setError("");

        try {

            await operation();

        } catch (exception) {

            setError(errorMessage(exception));

        } finally {

            busyRef.current = false;

            setBusy(false);
        }
    }

    // ======================================
    // CREATE CHECKOUT QUOTE
    // ======================================

    function confirmAddress() {

        perform(async () => {

            const cleanAddress =
                Object.fromEntries(
                    Object.entries(address).map(
                        ([key, value]) => [
                            key,
                            String(value ?? "").trim(),
                        ]
                    )
                );

            if (
                Object.values(cleanAddress)
                    .some(value => !value)
            ) {
                throw new Error(
                    "Please fill all delivery address fields."
                );
            }

            if (
                cleanAddress.country.toLowerCase() === "india" &&
                !/^[1-9]\d{5}$/.test(cleanAddress.postalCode)
            ) {
                throw new Error(
                    "Enter a valid six-digit Indian PIN code."
                );
            }

            if (
                !/^[A-Za-z0-9][A-Za-z0-9 -]{1,15}$/
                    .test(cleanAddress.postalCode)
            ) {
                throw new Error(
                    "Enter a valid postal code."
                );
            }

            if (!items.length) {

                throw new Error(
                    "Your cart is empty."
                );
            }

            /*
             * Send all requested food items together.
             * The backend determines eligible restaurants
             * and creates the pickup plan.
             */

            const response = await api.post(
                "/wallet/checkout-quote",
                {
                    deliveryLat:
                        location?.latitude ?? null,

                    deliveryLng:
                        location?.longitude ?? null,

                    items: items.map(item => ({
                        menuItemId: item.id,
                        quantity: item.quantity,
                    })),
                }
            );

            const result = response.data;

            const quotedTotal =
                Number(result.quote?.total);

            if (
                !result.quote?.restaurantId ||
                !Array.isArray(result.quote?.items) ||
                result.quote.items.length === 0 ||
                !Number.isFinite(quotedTotal) ||
                quotedTotal <= 0 ||
                !Number.isFinite(result.deliveryLat) ||
                !Number.isFinite(result.deliveryLng)
            ) {

                throw new Error(
                    "Invalid restaurant quote."
                );
            }

            setAddress(cleanAddress);

            setSelection(result);

            setAcceptedSimulation(false);

            setStep(2);

        });
    }

    // ======================================
    // VERIFY PAYMENT RECEIPT
    // ======================================

    function finish(data) {

        if (
            !data.order?.id ||
            data.payment?.order_id !== data.order.id ||
            !["SUCCEEDED", "REFUNDED"].includes(
                data.payment?.payment_status
            ) ||
            Number(data.payment.amount) !==
                Number(data.order.total)
        ) {

            throw new Error(
                "Payment could not be verified."
            );
        }

        setReceipt(data);

        setStep(3);

        completeCheckout();
    }

    // ======================================
    // ATOMIC CHECKOUT PAYMENT
    // ======================================

    function pay() {

        perform(async () => {

            let attempt = pendingCheckout;

            // Support previously saved checkout attempts.

            if (attempt && attempt.version !== 2) {

                const order = attempt.order?.id

                    ? await getCheckoutOrder(
                        attempt.order.id
                    )

                    : await createCheckoutOrder(
                        attempt.payload,
                        attempt.idempotencyKey
                    );

                saveCheckout({ ...attempt, order });

                if (order.payment_status === "PENDING") {

                    await payWithWallet(order.id);
                }

                finish(await fetchReceipt(order.id));

                return;
            }

            if (!attempt) {

                if (!selection?.quote) {

                    throw new Error(
                        "Confirm your delivery address first."
                    );
                }

                if (simulated && !acceptedSimulation) {

                    throw new Error(
                        "Please confirm simulated delivery."
                    );
                }

                const latestWallet =
                    await getWalletBalance();

                setWallet(latestWallet);

                if (Number(latestWallet.balance) < total) {

                    throw new Error(
                        "Insufficient Tomato Wallet balance."
                    );
                }

                attempt = {

                    version: 2,

                    idempotencyKey: crypto.randomUUID(),

                    payload: buildCheckoutPayload(
                        selection.quote,
                        selection.deliveryLat,
                        selection.deliveryLng
                    ),

                    quote: selection.quote,

                    address,
                    source,
                    method,
                    simulated,

                    checkoutItems: items,

                    order: null,
                };

                saveCheckout(attempt);
            }

            let response;

            try {

                response = await api.post(
                    "/payments/wallet/checkout",
                    {
                        order: attempt.payload,
                        address: attempt.address,
                        method: attempt.method,
                        simulated: Boolean(
                            attempt.simulated
                        ),
                    },
                    {
                        headers: {
                            "Idempotency-Key":
                                attempt.idempotencyKey,
                        },
                    }
                );

            } catch (exception) {

                /*
                 * Restart only after a known rejected checkout.
                 * Preserve the saved request for timeout,
                 * connection failure and unexpected server errors.
                 */

                if (shouldRefreshQuote(exception)) {

                    clearCheckout();

                    setStep(1);

                    setSelection(null);

                    setAcceptedSimulation(false);
                }

                throw exception;
            }

            finish(response.data);

        });
    }

    // ======================================
    // LEGACY CHECKOUT CANCELLATION
    // ======================================

    function cancelLegacyCheckout() {

        perform(async () => {

            const attempt = pendingCheckout;

            if (!attempt || attempt.version === 2) {
                return;
            }

            const order = attempt.order?.id

                ? await getCheckoutOrder(
                    attempt.order.id
                )

                : await createCheckoutOrder(
                    attempt.payload,
                    attempt.idempotencyKey
                );

            if (order.status !== "CANCELLED") {

                const cancelled =
                    await cancelCheckoutOrder(order.id);

                if (cancelled.status !== "CANCELLED") {

                    throw new Error(
                        "Cancellation could not be confirmed."
                    );
                }
            }

            clearCheckout();

            setStep(1);

            setSelection(null);

            onClose?.();

        });
    }

    // ======================================
    // COMPLETED CHECKOUT
    // ======================================

    if (receipt) {

        return (
            <>

                <StepIndicator step={3} />

                <ReceiptContent
                    receipt={receipt}
                    onClose={onClose}
                />

            </>
        );
    }

    // ======================================
    // EMPTY CART
    // ======================================

    if (!items.length && !pendingCheckout) {

        return (
            <div className="cs-empty">

                <ShoppingBag size={40} />

                <h2>Your cart is empty</h2>

                <Link
                    to="/"
                    className="cs-primary"
                    onClick={onClose}
                >
                    Explore food
                </Link>

            </div>
        );
    }

    // ======================================
    // MAIN CHECKOUT INTERFACE
    // ======================================

    return (
        <div className="cs-checkout">

            <StepIndicator step={step} />

            {error && (

                <div
                    className="cs-error"
                    role="alert"
                >
                    {error}
                </div>

            )}

            {step === 1 && (

                <DeliveryAddressForm
                    address={address}
                    setAddress={setAddress}
                    location={location}
                    setLocation={setLocation}
                    busy={busy}
                    onContinue={confirmAddress}
                />

            )}

            {step === 2 && (

                <div className="cs-payment">

                    <h2>
                        <Wallet size={24} />
                        Select payment method
                    </h2>

                    {pendingCheckout && (

                        <p className="cs-note">
                            Resuming your saved payment request.
                        </p>

                    )}

                    {/* Final server-quoted food summary */}

                    {Array.isArray(quote?.items) && (

                        <section className="cs-panel">

                            <h3>
                                <ShoppingBag size={18} />
                                Order summary
                            </h3>

                            {quote.items.map((item, index) => (

                                <div
                                    className="cs-row"
                                    key={item.menuItemId || index}
                                >

                                    <span>
                                        {item.quantity} × {item.name}
                                    </span>

                                    <strong>
                                        {coins(item.subtotal)}
                                    </strong>

                                </div>

                            ))}

                            <div className="cs-row cs-divider">

                                <strong>Total payable</strong>

                                <strong>{coins(total)}</strong>

                            </div>

                        </section>

                    )}

                    <div className="cs-methods">

                        {METHODS.map(({
                            id,
                            title,
                            Icon,
                        }) => (

                            <button
                                key={id}
                                type="button"
                                disabled={
                                    busy ||
                                    Boolean(pendingCheckout)
                                }
                                aria-pressed={method === id}
                                className={`cs-method ${
                                    method === id
                                        ? "selected"
                                        : ""
                                }`}
                                onClick={() => setMethod(id)}
                            >

                                <Icon size={24} />

                                <span>

                                    <strong>{title}</strong>

                                    <small>
                                        {id === "WALLET"
                                            ? `Balance: ${
                                                wallet
                                                    ? coins(wallet.balance)
                                                    : "Loading..."
                                            }`
                                            : "Simulated · Wallet funded"}
                                    </small>

                                </span>

                                <span className="cs-radio">

                                    {method === id && (
                                        <Check size={14} />
                                    )}

                                </span>

                            </button>

                        ))}

                    </div>

                    {simulated && (

                        <div className="da-compact-consent">

                            {!pendingCheckout ? (

                                <label className="da-demo-consent">

                                    <input
                                        type="checkbox"
                                        checked={acceptedSimulation}
                                        disabled={busy}
                                        onChange={event =>
                                            setAcceptedSimulation(
                                                event.target.checked
                                            )
                                        }
                                    />

                                    Continue with simulated delivery

                                </label>

                            ) : (

                                <small>
                                    Resuming simulated delivery
                                </small>

                            )}

                        </div>

                    )}

                    {insufficient && (

                        <div className="cs-error">

                            Insufficient wallet balance.{" "}

                            <Link
                                to="/arena"
                                onClick={onClose}
                            >
                                Earn more coins
                            </Link>

                        </div>

                    )}

                    <button
                        type="button"
                        className="cs-primary"
                        disabled={
                            busy ||
                            (
                                !pendingCheckout &&
                                (
                                    !wallet ||
                                    insufficient ||
                                    (
                                        simulated &&
                                        !acceptedSimulation
                                    )
                                )
                            )
                        }
                        onClick={pay}
                    >

                        {busy ? (

                            <>

                                <LoaderCircle
                                    className="da-spinner"
                                    size={18}
                                />

                                Processing...

                            </>

                        ) : pendingCheckout ? (

                            "Resume payment"

                        ) : (

                            `Pay ${coins(total)}`

                        )}

                    </button>

                    {!pendingCheckout && (

                        <button
                            type="button"
                            className="cs-secondary"
                            disabled={busy}
                            onClick={() => setStep(1)}
                        >

                            <ArrowLeft size={17} />

                            Previous step

                        </button>

                    )}

                    {pendingCheckout &&
                        pendingCheckout.version !== 2 && (

                            <button
                                type="button"
                                className="cs-secondary"
                                disabled={busy}
                                onClick={cancelLegacyCheckout}
                            >

                                Cancel previous checkout

                            </button>

                        )}

                </div>

            )}

        </div>
    );
}

// ==========================================
// CHECKOUT DIALOG EXPORT
// ==========================================

export function CheckoutDialog({
    directItem = null,
    onClose,
    open = true,
}) {

    const busyRef = useRef(false);

    if (!open) return null;

    return (
        <Dialog
            onClose={onClose}
            busyRef={busyRef}
        >

            <CheckoutContent
                directItem={directItem}
                onClose={onClose}
                busyRef={busyRef}
            />

        </Dialog>
    );
}

// ==========================================
// SHOPPING CART
// ==========================================

export function OrdersCart() {

    const {
        cart,
        cartCount,
        cartTotal,
        cartLocked,
        addItem,
        removeItem,
        deleteItem,
        pendingCheckout,
    } = useCart();

    const [open, setOpen] = useState(false);

    return (
        <>

            {(cart.length > 0 || pendingCheckout) && (

                <section className="cs-cart">

                    <header className="cs-cart-header">

                        <h2>
                            <ShoppingBag size={23} />
                            My cart ({cartCount})
                        </h2>

                    </header>

                    {cart.map(item => (

                        <div
                            className="cs-cart-item"
                            key={item.id}
                        >

                            {item.imageUrl && (

                                <img
                                    src={item.imageUrl}
                                    alt={item.name}
                                    onError={event => {
                                        event.currentTarget.hidden = true;
                                    }}
                                />

                            )}

                            <div className="cs-cart-name">

                                <strong>{item.name}</strong>

                                <small>
                                    {coins(item.price)} per item
                                </small>

                            </div>

                            <div className="cs-quantity">

                                <button
                                    type="button"
                                    disabled={cartLocked}
                                    aria-label={`Decrease ${item.name}`}
                                    onClick={() =>
                                        removeItem(item.id)
                                    }
                                >
                                    <Minus size={15} />
                                </button>

                                <span>{item.quantity}</span>

                                <button
                                    type="button"
                                    disabled={cartLocked}
                                    aria-label={`Increase ${item.name}`}
                                    onClick={() => addItem(item)}
                                >
                                    <Plus size={15} />
                                </button>

                            </div>

                            <strong>
                                {coins(
                                    Number(item.price) *
                                    item.quantity
                                )}
                            </strong>

                            <button
                                type="button"
                                className="cs-delete"
                                disabled={cartLocked}
                                aria-label={`Remove ${item.name}`}
                                onClick={() =>
                                    deleteItem(item.id)
                                }
                            >
                                <Trash2 size={17} />
                            </button>

                        </div>

                    ))}

                    <footer className="cs-cart-footer">

                        <div>

                            <small className="cs-muted">
                                Subtotal
                            </small>

                            <strong>
                                {coins(cartTotal)}
                            </strong>

                        </div>

                        <button
                            type="button"
                            className="cs-primary"
                            onClick={() => setOpen(true)}
                        >

                            {pendingCheckout
                                ? "Resume checkout"
                                : "Buy cart"}

                            <ArrowRight size={17} />

                        </button>

                    </footer>

                </section>

            )}

            {open && (

                <CheckoutDialog
                    onClose={() => setOpen(false)}
                />

            )}

        </>
    );
}

// ==========================================
// STANDALONE CHECKOUT PAGE
// ==========================================

export default function CheckoutPage() {

    const busyRef = useRef(false);

    return (
        <main className="cs-standalone">

            <CheckoutContent
                busyRef={busyRef}
            />

        </main>
    );
}