import OrdersCartTab from "../components/OrdersCartTab";

import "../styles/pages/OrdersPage.css";
import "../styles/pages/OrdersPremium.css";
import "../styles/pages/OrdersReceive.css";

export default function CartPage() {
    return (
        <main className="orders-page cart-standalone-page"
              aria-label="My shopping cart">
            <OrdersCartTab />
        </main>
    );
}