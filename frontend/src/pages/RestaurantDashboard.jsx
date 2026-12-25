import StaffDirectoryDashboard
    from "../components/StaffDirectoryDashboard";

import RestaurantWorkspacePage
    from "./RestaurantWorkspacePage";


export default function RestaurantDashboard() {

    return (

        <StaffDirectoryDashboard

            role="RESTAURANT"

            Workspace={RestaurantWorkspacePage}

        />

    );
}