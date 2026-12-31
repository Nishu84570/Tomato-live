import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import Workspace, { RealPartnerAdmin } from "../components/RealPartnerWorkspace";
import api from "../api/client";

vi.mock("../api/client", () => ({
    default: { get: vi.fn(), post: vi.fn() }
}));

const root = "/real/partner";
const admin = "/admin/real-partners/applications";
const at = "2026-12-31T06:00:00Z";

const application = {
    id: "app1",
    name: "Test Kitchen",
    city: "Meerut",
    status: "PENDING",
    description: "Sandbox kitchen",
    createdAt: at
};

const restaurant = {
    id: "r1",
    name: "Test Kitchen",
    city: "Meerut",
    active: true,
    memberRole: "OWNER"
};

const order = {
    id: "order001",
    placedAt: at,
    totalPaise: 14900,
    fulfillmentStatus: "PLACED",
    items: [{
        name: "Pizza",
        quantity: 1,
        unitPricePaise: 14900
    }]
};

const response = data => Promise.resolve({ data });

beforeEach(() => {
    api.get.mockReset();
    api.post.mockReset();
});

describe("Real restaurant partners", () => {
    it("submits application and displays pending approval", async () => {
        let submitted = false;

        api.get.mockImplementation(path => response(
            path === root + "/applications" && submitted
                ? [application] : []
        ));

        api.post.mockImplementation(() => {
            submitted = true;
            return response(application);
        });

        render(<Workspace/>);

        fireEvent.change(
            await screen.findByLabelText("Restaurant name"),
            { target: { value: "Test Kitchen" } }
        );

        fireEvent.change(screen.getByLabelText("City"), {
            target: { value: "Meerut" }
        });

        fireEvent.click(screen.getByRole("button", {
            name: "Submit application"
        }));

        await screen.findByText("Awaiting admin approval");

        expect(api.post).toHaveBeenCalledWith(
            root + "/applications",
            {
                name: "Test Kitchen",
                city: "Meerut",
                description: ""
            }
        );

        expect(screen.queryByRole("button", {
            name: "Submit application"
        })).not.toBeInTheDocument();
    });

    it("accepts a verified restaurant order", async () => {
        let accepted = false;

        api.get.mockImplementation(path => response(
            path === root + "/applications"
                ? [{ ...application, status: "APPROVED" }]
                : path === root + "/restaurants"
                    ? [restaurant]
                    : path.includes("/orders?")
                        ? [{
                            ...order,
                            fulfillmentStatus: accepted ? "ACCEPTED" : "PLACED"
                        }]
                        : []
        ));

        api.post.mockImplementation(() => {
            accepted = true;
            return response({});
        });

        render(<Workspace/>);

        fireEvent.click(await screen.findByRole("button", {
            name: "Accept order"
        }));

        await screen.findByRole("button", {
            name: "Start preparation"
        });

        expect(api.post).toHaveBeenCalledWith(
            root + "/restaurants/r1/orders/order001/action",
            { action: "ACCEPT", reason: null }
        );
    });

    it("submits approval to admin endpoint", async () => {
        let approved = false;

        api.get.mockImplementation(() =>
            response(approved ? [] : [application])
        );

        api.post.mockImplementation(() => {
            approved = true;
            return response({});
        });

        render(<RealPartnerAdmin/>);

        fireEvent.click(await screen.findByRole("button", {
            name: "Approve sandbox partner"
        }));

        await waitFor(() => expect(api.post).toHaveBeenCalledWith(
            admin + "/app1/review",
            {
                decision: "APPROVE",
                reason: "Sandbox partner approved"
            }
        ));

        await screen.findByText("No applications in this queue.");

        expect(screen.queryByRole("button", {
            name: "Approve sandbox partner"
        })).not.toBeInTheDocument();
    });
});