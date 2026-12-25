import {
    ClipboardList,
    Bike,
    CheckCircle2,
    XCircle,
    ShoppingCart,
} from "lucide-react";

import { useSearchParams } from "react-router-dom";


const TABS = [
    {
        value: "all",
        label: "All Orders",
        Icon: ClipboardList,
    },
    {
        value: "active",
        label: "Active Orders",
        Icon: Bike,
    },
    {
        value: "past",
        label: "Past Orders",
        Icon: CheckCircle2,
    },
    {
        value: "cancelled",
        label: "Cancelled Orders",
        Icon: XCircle,
    },
    {
        value: "cart",
        label: "My Cart",
        Icon: ShoppingCart,
    },
];


// =====================================================
// PERSIST SELECTED TAB IN URL
// =====================================================

export function useOrdersHistoryTab() {

    const [searchParams, setSearchParams] =
        useSearchParams();

    const requestedTab =
        searchParams.get("tab");

    const filter = TABS.some(
        tab => tab.value === requestedTab
    )
        ? requestedTab
        : "all";


    function setFilter(value) {

        const validTab = TABS.some(
            tab => tab.value === value
        );

        if (!validTab) return;


        setSearchParams(previous => {

            const next =
                new URLSearchParams(previous);

            next.set("tab", value);

            return next;

        }, {
            replace: true,
        });

    }


    return [
        filter,
        setFilter,
    ];

}


// =====================================================
// PREMIUM ORDER TABS
// =====================================================

export default function OrdersHistoryTabs({
    filter,
    onChange,
    cartCount = 0,
}) {

    return (
        <nav
            className="orders-history-tabs"
            aria-label="Order categories"
        >

            {TABS.map(({
                value,
                label,
                Icon,
            }) => (

                <button
                    key={value}
                    type="button"
                    className={`orders-history-tab tab-${value} ${
                        filter === value
                            ? "selected"
                            : ""
                    }`}
                    aria-pressed={filter === value}
                    onClick={() => onChange(value)}
                >

                    <Icon
                        size={19}
                        strokeWidth={1.8}
                    />


                    <span>{label}</span>


                    {value === "cart" &&
                        cartCount > 0 && (

                        <span className="orders-cart-count">

                            {cartCount}

                        </span>

                    )}

                </button>

            ))}

        </nav>
    );

}