import { useSearchParams } from "react-router-dom";

import {
    LayoutDashboard,
    ChefHat,
    Bike,
    Utensils,
} from "lucide-react";

import AdminOperationsPage
    from "./AdminOperationsPage";

import AdminManagement
    from "../components/AdminManagement";

import "../styles/components/AdminManagement.css";


const ADMIN_TABS = [

    {
        value: "overview",
        label: "Operations",
        icon: LayoutDashboard,
    },

    {
        value: "restaurants",
        label: "Restaurants",
        icon: ChefHat,
    },

    {
        value: "riders",
        label: "Riders",
        icon: Bike,
    },

    {
        value: "food",
        label: "Food items",
        icon: Utensils,
    },
];


export default function AdminDashboard() {

    const [searchParams, setSearchParams] =
        useSearchParams();


    const requestedTab =
        searchParams.get("tab") || "overview";


    const active = ADMIN_TABS.some(

        tab => tab.value === requestedTab

    )

        ? requestedTab

        : "overview";


    // ==========================================
    // PERSIST SELECTED TAB IN URL
    // ==========================================

    function changeTab(value) {

        if (value === active) {

            return;
        }


        const next =
            new URLSearchParams(searchParams);


        if (value === "overview") {

            next.delete("tab");

        } else {

            next.set("tab", value);
        }


        setSearchParams(next);
    }


    return (

        <div className="am-shell">

            <nav

                className="am-navigation"

                aria-label="Admin management"
            >

                {ADMIN_TABS.map(tab => {

                    const Icon = tab.icon;


                    return (

                        <button

                            key={tab.value}

                            type="button"

                            className={

                                active === tab.value

                                    ? "am-nav-active"

                                    : ""
                            }

                            aria-pressed={
                                active === tab.value
                            }

                            onClick={() =>
                                changeTab(tab.value)
                            }
                        >

                            <Icon size={19} />

                            <span>

                                {tab.label}

                            </span>

                        </button>
                    );
                })}

            </nav>


            {active === "overview" ? (

                <AdminOperationsPage />

            ) : (

                <AdminManagement

                    key={active}

                    type={active}
                />
            )}

        </div>
    );
}