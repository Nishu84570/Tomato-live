import {
    describe,
    it,
    expect,
    vi,
    beforeEach,
} from "vitest";

import api, {
    readSession,
} from "../api/client";

import {
    askSupport,
    readConversation,
    saveConversation,
} from "../api/support";

import {
    getNotifications,
    getUnreadCount,
    markNotificationAsRead,
    markAllNotificationsAsRead,
    deleteNotification,
    connectNotificationStream,
} from "../api/notifications";

import {
    getOperationsDashboard,
    getOrderDelay,
    getOrderStatusData,
    formatPercentage,
} from "../api/operations";

import {
    getRestaurantWorkspace,
    getRiderWorkspace,
    acceptRiderOffer,
    rejectRiderOffer,
    sendRiderLocation,
    updateActorOrderStatus,
    formatCountdown,
    remainingSeconds,
} from "../api/actors";

vi.mock("../api/client", () => ({
    default: {
        get: vi.fn(),

        post: vi.fn(),

        patch: vi.fn(),

        delete: vi.fn(),

        defaults: {
            baseURL: "/api",
        },
    },

    readSession: vi.fn(),

    getApiError: vi.fn(
        (error) => error.message
    ),
}));

const ORDER_ID =
    "11111111-1111-4111-8111-111111111111";

const RIDER_ID =
    "22222222-2222-4222-8222-222222222222";

const OFFER_ID =
    "33333333-3333-4333-8333-333333333333";

const NOTIFICATION_ID =
    "44444444-4444-4444-8444-444444444444";

beforeEach(() => {
    vi.resetAllMocks();
});

describe("AI Support API", () => {
    it("submits the selected order and question", async () => {
        const response = {
            order_id: ORDER_ID,

            answer: "Your order is READY.",

            status: "READY",

            tools_used: [
                "get_order_status",
                "classify_order_delay",
            ],
        };

        api.post.mockResolvedValue({
            data: response,
        });

        const result = await askSupport(
            "  Where is my order?  ",
            ORDER_ID
        );

        expect(api.post).toHaveBeenCalledWith(
            "/support/ask",

            {
                question: "Where is my order?",

                order_id: ORDER_ID,
            },

            expect.objectContaining({
                timeout: 60000,
            })
        );

        expect(result).toEqual(response);
    });

    it("rejects blank questions locally", async () => {
        await expect(
            askSupport("   ", ORDER_ID)
        ).rejects.toThrow();

        expect(api.post).not.toHaveBeenCalled();
    });

    it("rejects questions exceeding 2000 characters", async () => {
        await expect(
            askSupport(
                "a".repeat(2001),
                ORDER_ID
            )
        ).rejects.toThrow();

        expect(api.post).not.toHaveBeenCalled();
    });

    it("requires a selected order", async () => {
        await expect(
            askSupport(
                "Where is my order?",
                null
            )
        ).rejects.toThrow();

        expect(api.post).not.toHaveBeenCalled();
    });

    it("rejects responses belonging to another order", async () => {
        api.post.mockResolvedValue({
            data: {
                answer: "Delivered",

                order_id: "another-order",
            },
        });

        await expect(
            askSupport(
                "Where is my order?",
                ORDER_ID
            )
        ).rejects.toThrow(
            "An invalid support response was received."
        );
    });

    it("does not invent a response when the server fails", async () => {
        api.post.mockRejectedValue(
            new Error("Server unavailable")
        );

        await expect(
            askSupport(
                "Where is my order?",
                ORDER_ID
            )
        ).rejects.toThrow(
            "Server unavailable"
        );
    });

    it("preserves separate conversation history per order", () => {
        const messages = [
            {
                role: "user",

                text: "Where is my order?",
            },
        ];

        saveConversation(
            "customer-1",
            ORDER_ID,
            messages
        );

        expect(
            readConversation(
                "customer-1",
                ORDER_ID
            )
        ).toEqual(messages);

        expect(
            readConversation(
                "customer-1",
                "another-order"
            )
        ).toEqual([]);
    });

    it("isolates conversation history between customers", () => {
        saveConversation(
            "customer-1",
            ORDER_ID,
            [{ text: "Private order question" }]
        );

        expect(
            readConversation(
                "customer-2",
                ORDER_ID
            )
        ).toEqual([]);
    });

    it("limits stored conversation history", () => {
        const messages = Array.from(
            { length: 50 },

            (_, index) => ({
                text: `Message ${index}`,
            })
        );

        saveConversation(
            "customer-1",
            ORDER_ID,
            messages
        );

        const stored = readConversation(
            "customer-1",
            ORDER_ID
        );

        expect(stored).toHaveLength(40);

        expect(stored[0].text).toBe(
            "Message 10"
        );
    });
});

describe("Notification API", () => {
    it("requests paginated unread notifications", async () => {
        api.get.mockResolvedValue({
            data: {
                notifications: [],

                page: 2,

                size: 15,

                totalElements: 40,

                totalPages: 3,

                unreadCount: 40,

                hasNext: false,
            },
        });

        const result =
            await getNotifications(
                2,
                15,
                true
            );

        expect(api.get).toHaveBeenCalledWith(
            "/notifications",

            expect.objectContaining({
                params: {
                    page: 2,

                    size: 15,

                    unreadOnly: true,
                },
            })
        );

        expect(result.totalPages).toBe(3);

        expect(result.unreadCount).toBe(40);
    });

    it("retrieves the unread count from the backend", async () => {
        api.get.mockResolvedValue({
            data: {
                unreadCount: 7,
            },
        });

        expect(
            await getUnreadCount()
        ).toBe(7);

        expect(api.get).toHaveBeenCalledWith(
            "/notifications/unread-count",
            expect.any(Object)
        );
    });

    it("marks an individual notification as read", async () => {
        api.patch.mockResolvedValue({
            data: {
                id: NOTIFICATION_ID,

                read: true,
            },
        });

        const result =
            await markNotificationAsRead(
                NOTIFICATION_ID
            );

        expect(api.patch).toHaveBeenCalledWith(
            `/notifications/${NOTIFICATION_ID}/read`,

            null,

            expect.any(Object)
        );

        expect(result.read).toBe(true);
    });

    it("marks all notifications as read", async () => {
        api.patch.mockResolvedValue({
            data: {
                updatedNotifications: 12,
            },
        });

        const result =
            await markAllNotificationsAsRead();

        expect(api.patch).toHaveBeenCalledWith(
            "/notifications/read-all",

            null,

            expect.any(Object)
        );

        expect(
            result.updatedNotifications
        ).toBe(12);
    });

    it("deletes the requested notification", async () => {
        api.delete.mockResolvedValue({
            status: 204,
        });

        await deleteNotification(
            NOTIFICATION_ID
        );

        expect(api.delete).toHaveBeenCalledWith(
            `/notifications/${NOTIFICATION_ID}`,

            expect.any(Object)
        );
    });

    it("does not connect to SSE without a token", async () => {
        vi.mocked(readSession).mockReturnValue(
            null
        );

        const fetchMock = vi.fn();

        vi.stubGlobal(
            "fetch",
            fetchMock
        );

        const controller =
            new AbortController();

        const onStatus = vi.fn();

        await connectNotificationStream({
            signal: controller.signal,

            onStatus,
        });

        expect(
            fetchMock
        ).not.toHaveBeenCalled();

        expect(onStatus).toHaveBeenCalledWith(
            "offline"
        );
    });

    it("authenticates an SSE connection and processes notification events", async () => {
        vi.mocked(readSession).mockReturnValue({
            token: "test-token",
        });

        const encoder = new TextEncoder();

        const stream = new ReadableStream({
            start(controller) {
                controller.enqueue(
                    encoder.encode(
                        'event: connected\r\ndata: {"connected":true}\r\n\r\n'
                    )
                );

                controller.enqueue(
                    encoder.encode(
                        "event: notifi"
                    )
                );

                controller.enqueue(
                    encoder.encode(
                        'cation\ndata: {"id":"notification-1"}\n\n'
                    )
                );

                controller.close();
            },
        });

        const fetchMock = vi.fn()
            .mockResolvedValue({
                ok: true,

                status: 200,

                headers: {
                    get: () =>
                        "text/event-stream",
                },

                body: stream,
            });

        vi.stubGlobal(
            "fetch",
            fetchMock
        );

        const controller =
            new AbortController();

        const onStatus = vi.fn();

        const onEvent = vi.fn((event) => {
            if (event === "notification") {
                controller.abort();
            }
        });

        await connectNotificationStream({
            signal: controller.signal,

            onStatus,

            onEvent,
        });

        expect(fetchMock).toHaveBeenCalledWith(
            "/api/notifications/stream",

            expect.objectContaining({
                headers: {
                    Authorization:
                        "Bearer test-token",

                    Accept: "text/event-stream",
                },
            })
        );

        expect(onStatus).toHaveBeenCalledWith(
            "connected"
        );

        expect(onEvent).toHaveBeenCalledWith(
            "notification"
        );
    });
});

describe("Operations API", () => {
    it("combines all dashboard responses", async () => {
        api.get.mockImplementation(
            async (path) => {
                switch (path) {
                    case "/ops/overview":
                        return {
                            data: {
                                totalOrders: 300,
                            },
                        };

                    case "/ops/dispatch":
                        return {
                            data: {
                                onlineRiders: 100,
                            },
                        };

                    case "/ops/delays":
                        return {
                            data: {
                                delayedOrders: 0,
                            },
                        };

                    default:
                        throw new Error(
                            "Unexpected endpoint"
                        );
                }
            }
        );

        const result =
            await getOperationsDashboard();

        expect(
            result.overview.totalOrders
        ).toBe(300);

        expect(
            result.dispatch.onlineRiders
        ).toBe(100);

        expect(
            result.delays.delayedOrders
        ).toBe(0);

        expect(api.get).toHaveBeenCalledTimes(3);

        expect(api.get).toHaveBeenCalledWith(
            "/ops/delays",

            expect.objectContaining({
                params: {
                    limit: 30,
                },
            })
        );
    });

    it("retrieves an individual order assessment", async () => {
        const assessment = {
            toolName: "classify_order_delay",

            delay: {
                reason: "RIDER_ASSIGNMENT_DELAY",

                delayDetected: true,
            },
        };

        api.get.mockResolvedValue({
            data: assessment,
        });

        expect(
            await getOrderDelay(ORDER_ID)
        ).toEqual(assessment);

        expect(api.get).toHaveBeenCalledWith(
            `/ops/orders/${ORDER_ID}/delay`,

            expect.any(Object)
        );
    });

    it("does not display unavailable utilization as zero", () => {
        expect(
            formatPercentage(null)
        ).toBe("Unavailable");

        expect(
            formatPercentage(75)
        ).toBe("75.0%");
    });

    it("builds chart values from actual order data", () => {
        const result = getOrderStatusData({
            placedOrders: 10,

            acceptedOrders: 5,

            readyOrders: 8,

            pickedUpOrders: 7,

            deliveredOrders: 100,

            cancelledOrders: 2,
        });

        expect(result).toHaveLength(6);

        expect(
            result.reduce(
                (sum, entry) =>
                    sum + entry.value,
                0
            )
        ).toBe(132);
    });
});

describe("Actor workspace API", () => {
    it("requests the restaurant workspace with pagination", async () => {
        api.get.mockResolvedValue({
            data: {
                orders: [],

                page: 0,

                hasNext: false,
            },
        });

        await getRestaurantWorkspace(0);

        expect(api.get).toHaveBeenCalledWith(
            "/restaurants/me/workspace",

            expect.objectContaining({
                params: {
                    page: 0,

                    size: 30,
                },
            })
        );
    });

    it("retrieves the authenticated rider workspace", async () => {
        api.get.mockResolvedValue({
            data: {
                capacity: 2,

                occupiedSlots: 1,

                availableSlots: 1,
            },
        });

        const result =
            await getRiderWorkspace();

        expect(api.get).toHaveBeenCalledWith(
            "/rider-dashboard/me",

            expect.any(Object)
        );

        expect(result.availableSlots).toBe(1);
    });

    it("accepts a delivery using the required offer contract", async () => {
        api.post.mockResolvedValue({
            data: {
                id: ORDER_ID,

                rider_id: RIDER_ID,

                status: "READY",
            },
        });

        const result = await acceptRiderOffer(
            RIDER_ID,
            OFFER_ID
        );

        expect(api.post).toHaveBeenCalledWith(
            `/riders/${RIDER_ID}/offers/${OFFER_ID}/accept`,

            null,

            expect.any(Object)
        );

        expect(result.rider_id).toBe(RIDER_ID);
    });

    it("rejects a delivery offer", async () => {
        api.post.mockResolvedValue({
            status: 204,
        });

        await rejectRiderOffer(
            RIDER_ID,
            OFFER_ID
        );

        expect(api.post).toHaveBeenCalledWith(
            `/riders/${RIDER_ID}/offers/${OFFER_ID}/reject`,

            null,

            expect.any(Object)
        );
    });

    it("sends actual latitude and longitude in the location payload", async () => {
        api.post.mockResolvedValue({
            data: {
                online: true,
            },
        });

        await sendRiderLocation(
            RIDER_ID,
            28.9845,
            77.7064
        );

        expect(api.post).toHaveBeenCalledWith(
            `/riders/${RIDER_ID}/location`,

            {
                lat: 28.9845,

                lng: 77.7064,
            },

            expect.objectContaining({
                timeout: 5000,
            })
        );
    });

    it("submits order status transitions to the backend", async () => {
        api.post.mockResolvedValue({
            data: {
                id: ORDER_ID,

                status: "PICKED_UP",
            },
        });

        await updateActorOrderStatus(
            ORDER_ID,
            "PICKED_UP"
        );

        expect(api.post).toHaveBeenCalledWith(
            `/orders/${ORDER_ID}/status`,

            {
                status: "PICKED_UP",
            },

            expect.any(Object)
        );
    });

    it("calculates offer countdown consistently", () => {
        const now = Date.parse(
            "2026-12-22T12:00:00Z"
        );

        expect(
            remainingSeconds(
                "2026-12-22T12:00:30Z",
                now
            )
        ).toBe(30);

        expect(
            formatCountdown(30)
        ).toBe("00:30");
    });

    it("never displays negative time for an expired offer", () => {
        const now = Date.parse(
            "2026-12-22T12:01:00Z"
        );

        expect(
            remainingSeconds(
                "2026-12-22T12:00:30Z",
                now
            )
        ).toBe(0);

        expect(
            formatCountdown(-10)
        ).toBe("00:00");
    });

    it("propagates expired offer errors instead of inventing acceptance", async () => {
        const error = new Error(
            "Offer has expired"
        );

        error.response = {
            status: 409,
        };

        api.post.mockRejectedValue(error);

        await expect(
            acceptRiderOffer(
                RIDER_ID,
                OFFER_ID
            )
        ).rejects.toThrow(
            "Offer has expired"
        );
    });
});
