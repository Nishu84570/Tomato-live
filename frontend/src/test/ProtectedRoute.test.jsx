import {
    describe,
    it,
    expect,
    vi,
} from "vitest";

import {
    render,
    screen,
} from "@testing-library/react";

import {
    MemoryRouter,
    Routes,
    Route,
    useLocation,
} from "react-router-dom";

import {
    useAuth,
} from "../context/AuthContext";

import {
    ProtectedRoute,
    ROLE_HOME_ROUTES,
} from "../components/layout/SiteLayout";

vi.mock("../context/AuthContext", () => ({
    useAuth: vi.fn(),
}));

vi.mock("../components/layout/SiteHeader", () => ({
    default: () => null,

    Brand: () => null,
}));

function DestinationProbe() {
    const location = useLocation();

    return (
        <div data-testid="destination">
            {location.pathname}
        </div>
    );
}

function renderProtectedRoute(
    auth,
    allowedRoles
) {
    vi.mocked(useAuth).mockReturnValue({
        user: null,

        loading: false,

        ...auth,
    });

    return render(
        <MemoryRouter
            initialEntries={["/protected"]}
        >
            <Routes>
                <Route
                    path="/protected"
                    element={
                        <ProtectedRoute
                            roles={allowedRoles}
                        >
                            <div>
                                Restricted workspace
                            </div>
                        </ProtectedRoute>
                    }
                />

                <Route
                    path="*"
                    element={<DestinationProbe />}
                />
            </Routes>
        </MemoryRouter>
    );
}

describe("ProtectedRoute", () => {
    it("shows loading state during authentication", () => {
        renderProtectedRoute(
            {
                user: null,
                loading: true,
            },
            ["CUSTOMER"]
        );

        expect(
            screen.getByRole("status")
        ).toHaveTextContent(
            "Loading Tomato AI"
        );

        expect(
            screen.queryByText(
                "Restricted workspace"
            )
        ).not.toBeInTheDocument();
    });

    it("redirects unauthenticated users to login", () => {
        renderProtectedRoute(
            {
                user: null,
            },
            ["CUSTOMER"]
        );

        expect(
            screen.getByTestId("destination")
        ).toHaveTextContent("/login");
    });

    it("allows an authenticated user when roles are not restricted", () => {
        renderProtectedRoute(
            {
                user: {
                    id: "customer-1",
                    role: "CUSTOMER",
                },
            }
        );

        expect(
            screen.getByText(
                "Restricted workspace"
            )
        ).toBeInTheDocument();
    });

    it("redirects an unknown role to home", () => {
        renderProtectedRoute(
            {
                user: {
                    id: "unknown-1",
                    role: "UNKNOWN",
                },
            },
            ["ADMIN"]
        );

        expect(
            screen.getByTestId("destination")
        ).toHaveTextContent(/^\/$/);
    });

    const roles = [
        "CUSTOMER",
        "RESTAURANT",
        "RIDER",
        "ADMIN",
    ];

    const authorizationCases = roles.flatMap(
        (actualRole) =>
            roles.map((requiredRole) => ({
                actualRole,
                requiredRole,
                allowed:
                    actualRole === requiredRole,
            }))
    );

    it.each(authorizationCases)(
        "$actualRole accessing $requiredRole workspace: allowed=$allowed",

        ({
            actualRole,
            requiredRole,
            allowed,
        }) => {
            renderProtectedRoute(
                {
                    user: {
                        id: "actor-1",
                        name: "Test actor",
                        role: actualRole,
                    },
                },
                [requiredRole]
            );

            if (allowed) {
                expect(
                    screen.getByText(
                        "Restricted workspace"
                    )
                ).toBeInTheDocument();
            } else {
                expect(
                    screen.queryByText(
                        "Restricted workspace"
                    )
                ).not.toBeInTheDocument();

                expect(
                    screen.getByTestId(
                        "destination"
                    )
                ).toHaveTextContent(
                    ROLE_HOME_ROUTES[actualRole]
                );
            }
        }
    );
});