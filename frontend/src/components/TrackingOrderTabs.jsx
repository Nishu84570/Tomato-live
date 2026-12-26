import {
    useEffect,
    useState,
} from "react";

import {
    Bike,
    CheckCircle2,
    PackageCheck,
    LoaderCircle,
    ChevronLeft,
    ChevronRight,
    WifiOff,
} from "lucide-react";

import api from "../api/client";

import {
    getOrderHistory,
} from "../api/orders";

import usePersistentTrackingTab from
    "../hooks/usePersistentTrackingTab";

import "../styles/components/TrackingOrderTabs.css";


// =====================================================
// CONFIGURATION
// =====================================================

const PAGE_SIZE = 12;

const REFRESH_INTERVAL = 5000;


const TABS = [
    {
        id: "completed",
        label: "Delivery Completed",
        Icon: CheckCircle2,
    },
    {
        id: "receive",
        label: "Receive Order",
        Icon: PackageCheck,
    },
    {
        id: "moving",
        label: "On the Way",
        Icon: Bike,
    },
];


// =====================================================
// DETERMINE ORDER CATEGORY
// =====================================================

function getCategory(order, confirmation) {

    if (order.status === "CANCELLED" || confirmation?.status === "CANCELLED") {

        return null;

    }


    if (
        order.status === "DELIVERED" ||
        confirmation?.verified ||
        confirmation?.verifiedAt ||
        confirmation?.status === "DELIVERED"
    ) {

        return "completed";

    }


    if (
        order.status === "PICKED_UP" &&
        (
            confirmation?.arrived ||
            confirmation?.arrivedAt ||
            order.arrived_at ||
            order.eta_source === "AWAITING_CONFIRMATION"
        )
    ) {

        return "receive";

    }


    return "moving";

}


// =====================================================
// TRACKING ORDER TABS
// =====================================================

export default function TrackingOrderTabs({
    OrderCard,
}) {


    // =================================================
    // PERSIST SELECTED TAB
    // =================================================

    const [savedTab, setActiveTab] =
        usePersistentTrackingTab("moving");


    // Protect against an invalid stored tab value.

    const activeTab = TABS.some(
        tab => tab.id === savedTab
    )
        ? savedTab
        : "moving";


    const [orders, setOrders] =
        useState([]);


    const [confirmations, setConfirmations] =
        useState({});


    const [loading, setLoading] =
        useState(true);


    const [error, setError] =
        useState("");


    const [page, setPage] =
        useState(0);


    const [reload, setReload] =
        useState(0);


    // =================================================
    // LOAD ORDERS AND ACTUAL ARRIVAL STATUS
    // =================================================

    useEffect(() => {

        const controller =
            new AbortController();

        let disposed = false;

        let timer;


        async function refresh() {

            try {

                // Retrieve all pages of order history.

                const first =
                    await getOrderHistory(
                        0,
                        100,
                        controller.signal
                    );


                const allOrders = [

                    ...first.orders,

                ];


                for (
                    let index = 1;
                    index < first.totalPages;
                    index++
                ) {

                    if (disposed) {

                        return;

                    }


                    const next =
                        await getOrderHistory(
                            index,
                            100,
                            controller.signal
                        );


                    allOrders.push(

                        ...next.orders

                    );

                }


                if (disposed) {

                    return;

                }


                // Remove duplicate orders.

                const uniqueOrders =
                    Array.from(

                        new Map(

                            allOrders.map(order => [

                                order.id,

                                order,

                            ])

                        ).values()

                    );


                // Only picked-up orders require
                // delivery confirmation checks.

                const pickedUpOrders =
                    uniqueOrders.filter(

                        order =>
                            order.status === "PICKED_UP"

                    );


                const latestConfirmations = {};


                // Limit concurrent API requests.

                for (
                    let index = 0;
                    index < pickedUpOrders.length;
                    index += 8
                ) {

                    if (disposed) {

                        return;

                    }


                    const batch =
                        pickedUpOrders.slice(
                            index,
                            index + 8
                        );


                    await Promise.allSettled(

                        batch.map(async order => {

                            const response =
                                await api.get(

                                    `/orders/${order.id}/delivery-confirmation`,

                                    {
                                        signal:
                                            controller.signal,
                                    }

                                );


                            latestConfirmations[order.id] =
                                response.data;

                        })

                    );

                }


                if (disposed) {

                    return;

                }


                setOrders(uniqueOrders);


                setConfirmations(previous => ({

                    ...previous,

                    ...latestConfirmations,

                }));


                // Do not automatically change the selected tab.
                // The user's saved selection must remain active.


                setError("");

            } catch {

                if (!disposed) {

                    setError(
                        "Unable to refresh your orders."
                    );

                }

            } finally {

                if (!disposed) {

                    setLoading(false);


                    timer = setTimeout(

                        refresh,

                        REFRESH_INTERVAL

                    );

                }

            }

        }


        refresh();


        return () => {

            disposed = true;

            controller.abort();

            clearTimeout(timer);

        };

    }, [reload]);


    // =================================================
    // FILTER ORDERS BY ACTIVE TAB
    // =================================================

    const filteredOrders =
        orders.filter(

            order =>

                getCategory(
                    order,
                    confirmations[order.id]
                ) === activeTab

        );


    // =================================================
    // CATEGORY PAGINATION
    // =================================================

    const totalPages =
        Math.max(

            1,

            Math.ceil(
                filteredOrders.length / PAGE_SIZE
            )

        );


    const currentPage =
        Math.min(

            page,

            totalPages - 1

        );


    const visibleOrders =
        filteredOrders.slice(

            currentPage * PAGE_SIZE,

            (currentPage + 1) * PAGE_SIZE

        );


    // =================================================
    // ACTIVE TAB CONFIGURATION
    // =================================================

    const ActiveIcon =
        TABS.find(
            tab => tab.id === activeTab
        )?.Icon || Bike;


    const emptyMessages = {

        completed:
            "No completed deliveries yet.",

        receive:
            "No parcels waiting to be received.",

        moving:
            "No active deliveries right now.",

    };


    // =================================================
    // HANDLE USER TAB SELECTION
    // =================================================

    function handleTabChange(tabId) {

        if (
            !TABS.some(
                tab => tab.id === tabId
            )
        ) {

            return;

        }


        setActiveTab(tabId);

        setPage(0);

    }


    // =================================================
    // RENDER
    // =================================================

    return (
        <main className="tracking-page">


            {/* PAGE HEADING */}

            <header className="tracking-premium-heading">

                <h1>

                    Track your delivery

                </h1>


                <p>

                    Select an order to view its delivery status.

                </p>

            </header>


            {/* DELIVERY CATEGORY TABS */}

            <nav
                className="tracking-category-tabs"
                aria-label="Delivery categories"
            >

                {TABS.map(tab => {

                    const Icon = tab.Icon;

                    return (
                        <button
                            key={tab.id}
                            type="button"

                            aria-pressed={
                                activeTab === tab.id
                            }

                            className={`
                                tracking-category-tab
                                ${tab.id}
                                ${
                                    activeTab === tab.id
                                        ? "active"
                                        : ""
                                }
                            `}

                            onClick={() =>
                                handleTabChange(tab.id)
                            }
                        >

                            <Icon size={20} />


                            <span>

                                {tab.label}

                            </span>

                        </button>
                    );

                })}

            </nav>


            {/* ERROR MESSAGE */}

            {error && (

                <div className="tracking-error">

                    <WifiOff size={18} />


                    <span>

                        {error}

                    </span>


                    <button
                        type="button"
                        onClick={() =>
                            setReload(value => value + 1)
                        }
                    >

                        Retry

                    </button>

                </div>

            )}


            {/* ORDER LIST */}

            <section className="tracking-card tracking-picker-card">

                {loading ? (

                    <div className="tracking-empty">

                        <LoaderCircle
                            size={34}
                            className="tracking-spin"
                        />


                        <p>

                            Loading orders...

                        </p>

                    </div>

                ) : visibleOrders.length === 0 ? (

                    <div className="tracking-empty">

                        <ActiveIcon size={38} />


                        <p>

                            {emptyMessages[activeTab]}

                        </p>

                    </div>

                ) : (

                    <div className="tracking-order-list tracking-tab-order-grid">

                        {visibleOrders.map(order => (

                            <OrderCard

                                key={order.id}

                                order={

                                    getCategory(
                                        order,
                                        confirmations[order.id]
                                    ) === "completed"

                                        ? {

                                            ...order,

                                            status: "DELIVERED",

                                        }

                                        : order

                                }

                                confirmation={
                                    confirmations[order.id]
                                }

                            />

                        ))}

                    </div>

                )}

            </section>


            {/* PAGINATION */}

            {!loading && totalPages > 1 && (

                <nav
                    className="tracking-pagination"
                    aria-label="Tracking order pagination"
                >

                    <button
                        className="tracking-secondary"
                        type="button"

                        disabled={
                            currentPage === 0
                        }

                        onClick={() =>
                            setPage(currentPage - 1)
                        }
                    >

                        <ChevronLeft size={17} />

                        Previous

                    </button>


                    <span>

                        Page {currentPage + 1} of {totalPages}

                    </span>


                    <button
                        className="tracking-secondary"
                        type="button"

                        disabled={
                            currentPage + 1 >= totalPages
                        }

                        onClick={() =>
                            setPage(currentPage + 1)
                        }
                    >

                        Next

                        <ChevronRight size={17} />

                    </button>

                </nav>

            )}

        </main>
    );

}