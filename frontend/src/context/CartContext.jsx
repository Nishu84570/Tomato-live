import {
    createContext,
    useContext,
    useRef,
    useState,
} from "react";

import { useAuth } from "./AuthContext";

const CartContext = createContext(null);

const MAX_ITEMS = 50;

const MAX_QUANTITY = 50;


// ==========================================
// STORAGE
// ==========================================

function readStorage(key, fallback) {

    try {

        const value =
            sessionStorage.getItem(key);

        return value

            ? JSON.parse(value)

            : fallback;

    } catch {

        return fallback;
    }
}


// ==========================================
// MAIN PROVIDER
// ==========================================

export function CartProvider({ children }) {

    const { user } =
        useAuth();

    return (

        <CustomerCartProvider

            key={user?.id || "guest"}

            user={user}

        >

            {children}

        </CustomerCartProvider>
    );
}


// ==========================================
// CUSTOMER CART
// ==========================================

function CustomerCartProvider({

    user,

    children,

}) {

    const cartKey =

        `tomato_cart_${user?.id || "guest"}`;

    const checkoutKey =

        `tomato_checkout_${user?.id || "guest"}`;


    const [cart, setCart] =

        useState(() => {

            const saved =

                readStorage(cartKey, []);

            return Array.isArray(saved)

                ? saved

                : [];
        });


    const [
        pendingCheckout,
        setPendingCheckout,
    ] = useState(() =>

        readStorage(
            checkoutKey,
            null
        )
    );


    const [
        cartMessage,
        setCartMessage,
    ] = useState("");


    const cartRef =
        useRef(cart);

    const checkoutRef =
        useRef(pendingCheckout);


    const isCustomer =

        user?.role === "CUSTOMER";


    const cartLocked =

        Boolean(pendingCheckout);


    // ======================================
    // SAVE CART
    // ======================================

    function commitCart(updater) {

        const previous =
            cartRef.current;

        const next =

            typeof updater === "function"

                ? updater(previous)

                : updater;

        if (next === previous) {

            return;
        }

        try {

            sessionStorage.setItem(

                cartKey,

                JSON.stringify(next)
            );

        } catch {

            // In-memory cart remains available.
        }

        cartRef.current = next;

        setCart(next);
    }


    // ======================================
    // VALIDATION
    // ======================================

    function reject(message) {

        setCartMessage(message);

        return {

            ok: false,

            message,
        };
    }


    function validationError() {

        if (!isCustomer) {

            return "Please sign in as a customer.";
        }

        if (checkoutRef.current) {

            return "Complete or cancel your pending checkout first.";
        }

        return null;
    }


    // ======================================
    // ADD FOOD ITEM
    //
    // Supports multiple restaurants.
    // ======================================

    function addItem(item) {

        const error =
            validationError();

        if (error) {

            return reject(error);
        }

        if (!item?.id

            || !item?.restaurantId) {

            return reject(
                "Invalid food item."
            );
        }

        const price =
            Number(item.price);

        if (

            item.price == null

            || !Number.isFinite(price)

            || price < 0

        ) {

            return reject(

                "Invalid food item price."
            );
        }

        const current =
            cartRef.current;


        // ==================================
        // SHARED FOOD KEY
        //
        // Same dish may be available at
        // multiple restaurants.
        // ==================================

        const foodKey =

            item.foodKey || item.id;


        // ==================================
        // TOTAL QUANTITY VALIDATION
        // ==================================

        const quantity = current

            .filter(entry =>

                (entry.foodKey || entry.id)

                    === foodKey
            )

            .reduce(

                (total, entry) =>

                    total + entry.quantity,

                0
            );

        if (quantity >= MAX_QUANTITY) {

            return reject(

                "Maximum quantity per dish is 50."
            );
        }


        // ==================================
        // FIND EXISTING MENU ITEM
        // ==================================

        const existing =

            current.find(

                entry => entry.id === item.id
            );

        if (!existing

            && current.length >= MAX_ITEMS) {

            return reject(

                "Your cart can contain up to 50 different items."
            );
        }


        // ==================================
        // UPDATE EXISTING ITEM QUANTITY
        // ==================================

        if (existing) {

            commitCart(previous =>

                previous.map(entry =>

                    entry.id === item.id

                        ? {

                            ...entry,

                            quantity:

                                entry.quantity + 1,
                        }

                        : entry
                )
            );

        } else {


            // ==============================
            // ADD NEW FOOD FROM ANY RESTAURANT
            // ==============================

            commitCart(previous => [

                ...previous,

                {

                    id: item.id,

                    foodKey,

                    restaurantId:

                        item.restaurantId,

                    restaurantName:

                        item.restaurantName || "",

                    name:

                        item.name,

                    category:

                        item.category,

                    vegetarian:

                        item.vegetarian,

                    price,

                    quantity: 1,

                    imageUrl:

                        item.imageUrl || null,
                },
            ]);
        }

        setCartMessage("");

        return {

            ok: true,

            message:

                `${item.name} added to cart`,
        };
    }


    // ======================================
    // REMOVE ONE QUANTITY
    // ======================================

    function removeItem(id) {

        const error =
            validationError();

        if (error) {

            return reject(error);
        }

        setCartMessage("");

        commitCart(previous =>

            previous

                .map(item =>

                    item.id === id

                        ? {

                            ...item,

                            quantity:

                                item.quantity - 1,
                        }

                        : item
                )

                .filter(item =>

                    item.quantity > 0
                )
        );

        return {

            ok: true,
        };
    }


    // ======================================
    // DELETE COMPLETE ITEM
    // ======================================

    function deleteItem(id) {

        const error =
            validationError();

        if (error) {

            return reject(error);
        }

        setCartMessage("");

        commitCart(previous =>

            previous.filter(

                item => item.id !== id
            )
        );

        return {

            ok: true,
        };
    }


    // ======================================
    // ITEM QUANTITY
    // ======================================

    function getQuantity(id) {

        return (

            cart.find(

                item => item.id === id

            )?.quantity || 0
        );
    }


    // ======================================
    // SAVE CHECKOUT ATTEMPT
    // ======================================

    function saveCheckout(checkout) {

        if (!checkout?.idempotencyKey) {

            throw new Error(

                "Invalid checkout attempt."
            );
        }

        const existing =
            checkoutRef.current;

        if (

            existing

            && existing.idempotencyKey

                !== checkout.idempotencyKey

        ) {

            throw new Error(

                "Another checkout is already in progress."
            );
        }

        sessionStorage.setItem(

            checkoutKey,

            JSON.stringify(checkout)
        );

        checkoutRef.current =
            checkout;

        setPendingCheckout(checkout);
    }


    // ======================================
    // CLEAR CHECKOUT
    // ======================================

    function clearCheckout() {

        try {

            sessionStorage.removeItem(
                checkoutKey
            );

        } catch {

            // Storage may be unavailable.
        }

        checkoutRef.current = null;

        setPendingCheckout(null);

        setCartMessage("");
    }


    // ======================================
    // COMPLETE CHECKOUT
    // ======================================

    function completeCheckout() {

        const source =

            checkoutRef.current?.source;

        // Direct purchase should not
        // empty the normal shopping cart.

        if (source !== "DIRECT") {

            commitCart([]);
        }

        clearCheckout();
    }


    // ======================================
    // CART METRICS
    // ======================================

    const cartCount = cart.reduce(

        (total, item) =>

            total + item.quantity,

        0
    );


    const cartTotal = cart.reduce(

        (total, item) =>

            total

            + Math.round(item.price * 100)

            * item.quantity,

        0

    ) / 100;


    const restaurantCount =

        new Set(

            cart

                .map(item => item.restaurantId)

                .filter(Boolean)

        ).size;


    const multiRestaurantCart =

        restaurantCount > 1;


    // ======================================
    // CONTEXT PROVIDER
    // ======================================

    return (

        <CartContext.Provider

            value={{

                cart,

                cartCount,

                cartTotal,

                cartMessage,

                cartLocked,

                pendingCheckout,

                restaurantCount,

                multiRestaurantCart,

                addItem,

                removeItem,

                deleteItem,

                getQuantity,

                saveCheckout,

                clearCheckout,

                completeCheckout,

            }}

        >

            {children}

        </CartContext.Provider>
    );
}


// ==========================================
// CART HOOK
// ==========================================

export function useCart() {

    const context =
        useContext(CartContext);

    if (!context) {

        throw new Error(

            "useCart must be used inside CartProvider."
        );
    }

    return context;
}