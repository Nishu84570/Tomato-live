import {
    describe,
    it,
    expect,
    beforeEach,
    vi,
} from "vitest";

import {
    render,
    screen,
    waitFor,
} from "@testing-library/react";

import userEvent from "@testing-library/user-event";

import {
    MemoryRouter,
    Routes,
    Route,
    useLocation,
} from "react-router-dom";

import WorkspacePage from "../pages/WorkspacePage";

import {
    useAuth,
} from "../context/AuthContext";

import {
    fetchWallet,
} from "../api/wallet";

import {
    formatCoins,
} from "../api/checkout";

import api from "../api/client";

// ==========================================
// MOCK AUTHENTICATION
// ==========================================

vi.mock("../context/AuthContext", () => ({

    useAuth: vi.fn(),

}));

// ==========================================
// MOCK WALLET SERVICE
// ==========================================

vi.mock("../api/wallet", () => ({

    fetchWallet: vi.fn(),

}));

// ==========================================
// MOCK API CLIENT
// ==========================================

vi.mock("../api/client", () => ({

    default: {
        get: vi.fn(),
        post: vi.fn(),
        put: vi.fn(),
        patch: vi.fn(),
        delete: vi.fn(),
    },

    getApiError: error =>
        error?.message || "Something went wrong",

    readSession: vi.fn(),

}));

// ==========================================
// MOCK HEADER
// ==========================================

vi.mock("../components/layout/SiteHeader", () => ({

    default: () => null,

    Brand: () => null,

}));

// ==========================================
// TEST DATA
// ==========================================

const CUSTOMER = {

    id: "customer-1",

    name: "Nishu Gupta",

    email: "customer@example.test",

    role: "CUSTOMER",

};

const ACCOUNT = {

    id: CUSTOMER.id,

    name: CUSTOMER.name,

    email: CUSTOMER.email,

    profilePhoto: null,

    totalOrders: 12,

    completedChallenges: 2,

};

const updateProfileName = vi.fn();

// ==========================================
// UTILITY FUNCTIONS
// ==========================================

function formatBalance(value) {

    return `${formatCoins(value)} TC`;
}

function DestinationProbe() {

    const location = useLocation();

    return (

        <div data-testid="destination">

            {location.pathname}

        </div>

    );
}

function renderWorkspace(user = CUSTOMER) {

    vi.mocked(useAuth).mockReturnValue({

        user,

        loading: false,

        updateProfileName,

    });

    return render(

        <MemoryRouter
            initialEntries={["/workspace"]}
        >

            <Routes>

                <Route
                    path="/workspace"
                    element={<WorkspacePage />}
                />

                <Route
                    path="*"
                    element={<DestinationProbe />}
                />

            </Routes>

        </MemoryRouter>

    );
}

// ==========================================
// COMMON TEST SETUP
// ==========================================

beforeEach(() => {

    vi.clearAllMocks();

    vi.mocked(api.get)

        .mockReset()

        .mockResolvedValue({

            data: { ...ACCOUNT },

        });

    vi.mocked(fetchWallet)

        .mockReset()

        .mockResolvedValue({

            balance: 500,

        });
});

// ==========================================
// CUSTOMER WORKSPACE TESTS
// ==========================================

describe("Customer workspace", () => {

    // ======================================
    // PROFILE INFORMATION
    // ======================================

    it("displays the authenticated customer profile", async () => {

        renderWorkspace();

        expect(

            screen.getByRole("heading", {

                name: "Hi, Nishu",

            })

        ).toBeInTheDocument();

        expect(

            screen.getByText(
                CUSTOMER.email
            )

        ).toBeInTheDocument();

        expect(

            screen.getByText(
                "Authenticated customer"
            )

        ).toBeInTheDocument();

        expect(

            await screen.findByText(
                formatBalance(500)
            )

        ).toBeInTheDocument();

        expect(api.get).toHaveBeenCalledWith(

            "/wallet/account",

            expect.objectContaining({

                signal: expect.anything(),

            })

        );

        expect(updateProfileName)
            .toHaveBeenCalledWith(

                CUSTOMER.id,

                CUSTOMER.name

            );
    });

    // ======================================
    // WALLET BALANCE
    // ======================================

    it("displays the actual wallet balance", async () => {

        vi.mocked(fetchWallet)
            .mockResolvedValue({

                balance: 750,

            });

        renderWorkspace();

        expect(

            await screen.findByText(
                formatBalance(750)
            )

        ).toBeInTheDocument();

        expect(fetchWallet)
            .toHaveBeenCalledTimes(1);

        expect(

            screen.getByRole("link", {

                name: /wallet balance/i,

            })

        ).toHaveAttribute(

            "href",

            "/wallet"

        );
    });

    // ======================================
    // CUSTOMER SERVICES NAVIGATION
    // ======================================

    it("provides the customer service navigation links", async () => {

        renderWorkspace();

        const links = [

            [
                "Order history",
                "/orders",
            ],

            [
                "Live delivery tracking",
                "/tracking",
            ],

            [
                "Tomato Wallet",
                "/wallet",
            ],

            [
                "Earning Arena",
                "/arena",
            ],

            [
                "Tomato AI Assistant",
                "/support",
            ],

        ];

        for (const [name, path] of links) {

            expect(

                screen.getByRole("link", {

                    name: new RegExp(name, "i"),

                })

            ).toHaveAttribute(

                "href",

                path

            );
        }

        expect(

            await screen.findByText(
                formatBalance(500)
            )

        ).toBeInTheDocument();
    });

    // ======================================
    // TOTAL ORDERS KPI
    // ======================================

    it("shows the actual total order count", async () => {

        vi.mocked(api.get)
            .mockResolvedValue({

                data: {

                    ...ACCOUNT,

                    totalOrders: 24,

                },

            });

        renderWorkspace();

        expect(

            await screen.findByText("24", {

                exact: true,

            })

        ).toBeInTheDocument();

        expect(

            screen.getByRole("link", {

                name: /total orders/i,

            })

        ).toHaveAttribute(

            "href",

            "/orders"

        );
    });

    // ======================================
    // COMPLETED CHALLENGES KPI
    // ======================================

    it("shows completed daily challenges", async () => {

        vi.mocked(api.get)
            .mockResolvedValue({

                data: {

                    ...ACCOUNT,

                    completedChallenges: 3,

                },

            });

        renderWorkspace();

        expect(

            await screen.findByText("3 / 3", {

                exact: true,

            })

        ).toBeInTheDocument();

        expect(

            screen.getByRole("link", {

                name: /today's challenges completed/i,

            })

        ).toHaveAttribute(

            "href",

            "/arena"

        );
    });

    // ======================================
    // WALLET ERROR HANDLING
    // ======================================

    it("shows a useful error when wallet retrieval fails", async () => {

        vi.mocked(fetchWallet)
            .mockRejectedValue(

                new Error("Wallet unavailable")

            );

        renderWorkspace();

        expect(

            await screen.findByRole("alert")

        ).toHaveTextContent(

            "Wallet unavailable"

        );

        expect(

            screen.getByRole("button", {

                name: "Retry",

            })

        ).toBeEnabled();

        // Profile information must remain visible.

        expect(

            screen.getByText(CUSTOMER.email)

        ).toBeInTheDocument();
    });

    // ======================================
    // RETRY FAILED REQUEST
    // ======================================

    it("retries wallet retrieval after a failure", async () => {

        const user = userEvent.setup();

        vi.mocked(fetchWallet)

            .mockRejectedValueOnce(

                new Error("Temporary failure")

            )

            .mockResolvedValueOnce({

                balance: 650,

            });

        renderWorkspace();

        expect(

            await screen.findByRole("alert")

        ).toHaveTextContent(

            "Temporary failure"

        );

        await user.click(

            screen.getByRole("button", {

                name: "Retry",

            })

        );

        expect(

            await screen.findByText(
                formatBalance(650)
            )

        ).toBeInTheDocument();

        expect(

            screen.queryByRole("alert")

        ).not.toBeInTheDocument();

        expect(fetchWallet)
            .toHaveBeenCalledTimes(2);
    });

    // ======================================
    // REFRESH ACCOUNT DATA
    // ======================================

    it("refreshes wallet data on user request", async () => {

        const user = userEvent.setup();

        vi.mocked(fetchWallet)

            .mockResolvedValueOnce({

                balance: 500,

            })

            .mockResolvedValueOnce({

                balance: 900,

            });

        renderWorkspace();

        expect(

            await screen.findByText(
                formatBalance(500)
            )

        ).toBeInTheDocument();

        await waitFor(() => {

            expect(

                screen.getByRole("button", {

                    name: "Refresh",

                })

            ).toBeEnabled();

        });

        await user.click(

            screen.getByRole("button", {

                name: "Refresh",

            })

        );

        expect(

            await screen.findByText(
                formatBalance(900)
            )

        ).toBeInTheDocument();

        expect(fetchWallet)
            .toHaveBeenCalledTimes(2);

        expect(api.get)
            .toHaveBeenCalledTimes(2);
    });

    // ======================================
    // PROFILE API ERROR HANDLING
    // ======================================

    it("preserves wallet balance when profile retrieval fails", async () => {

        vi.mocked(api.get)
            .mockRejectedValue(

                new Error("Account unavailable")

            );

        renderWorkspace();

        expect(

            await screen.findByRole("alert")

        ).toHaveTextContent(

            "Account unavailable"

        );

        expect(

            await screen.findByText(
                formatBalance(500)
            )

        ).toBeInTheDocument();

        expect(

            screen.getByRole("heading", {

                name: "Hi, Nishu",

            })

        ).toBeInTheDocument();
    });
});

// ==========================================
// ROLE BASED REDIRECTION TESTS
// ==========================================

describe("Role workspace redirection", () => {

    const roleCases = [

        ["ADMIN", "/admin"],

        ["RESTAURANT", "/restaurant"],

        ["RIDER", "/rider"],

    ];

    it.each(roleCases)(

        "redirects %s to %s",

        (role, path) => {

            renderWorkspace({

                id: "actor-1",

                role,

            });

            expect(

                screen.getByTestId(
                    "destination"
                )

            ).toHaveTextContent(path);

            expect(fetchWallet)
                .not.toHaveBeenCalled();

            expect(api.get)
                .not.toHaveBeenCalled();
        }
    );
});