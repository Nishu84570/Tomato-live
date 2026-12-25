import { Link } from "react-router-dom";

import {
    ArrowRight,
    ShoppingCart,
} from "lucide-react";

import { useCart } from "../context/CartContext";

import { OrdersCart } from "../pages/CheckoutPage";


// =====================================================
// SEPARATE CART TAB
// =====================================================

export default function OrdersCartTab() {

    const {
        cart,
        pendingCheckout,
    } = useCart();


    const isEmpty =
        cart.length === 0 &&
        !pendingCheckout;


    return (
        <section
            className="orders-cart-tab-panel"
            aria-label="Shopping cart"
        >

            <OrdersCart />


            {isEmpty && (

                <div className="orders-cart-empty">

                    <div className="orders-cart-empty-icon">

                        <ShoppingCart
                            size={44}
                            strokeWidth={1.7}
                        />

                    </div>


                    <h2>Your cart is empty</h2>


                    <p>

                        Discover your favourite food
                        and add delicious items to your cart.

                    </p>


                    <Link
                        to="/"
                        className="orders-browse-button"
                    >

                        Discover food

                        <ArrowRight size={18} />

                    </Link>

                </div>

            )}

        </section>
    );

}