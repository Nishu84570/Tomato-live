import {
    useEffect,
    useState,
} from "react";


const STORAGE_KEY =
    "tomato_live_tracking_selected_tab";


// =====================================================
// PERSIST LIVE TRACKING TAB
// =====================================================

export default function usePersistentTrackingTab(
    defaultTab
) {

    const [activeTab, setActiveTab] = useState(() => {

        try {

            const savedTab =
                sessionStorage.getItem(STORAGE_KEY);

            return savedTab || defaultTab;

        } catch {

            return defaultTab;

        }

    });


    useEffect(() => {

        try {

            sessionStorage.setItem(
                STORAGE_KEY,
                activeTab
            );

        } catch {

            // Browser storage may be unavailable.

        }

    }, [activeTab]);


    return [
        activeTab,
        setActiveTab,
    ];

}