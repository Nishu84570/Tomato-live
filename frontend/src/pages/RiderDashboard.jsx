import StaffDirectoryDashboard
    from "../components/StaffDirectoryDashboard";

import RiderWorkspacePage
    from "./RiderWorkspacePage";


export default function RiderDashboard() {

    return (

        <StaffDirectoryDashboard

            role="RIDER"

            Workspace={RiderWorkspacePage}

        />

    );
}