import api from "./client";

export const SUPPORT_QUESTIONS = [
    {
        id: "status",
        title: "Where is my order?",
        description: "Check current order status",
        question: "Where is my order?",
    },
    {
        id: "eta",
        title: "When will it arrive?",
        description: "Check estimated delivery time",
        question: "What is the estimated delivery time?",
    },
    {
        id: "delay",
        title: "Why is my order late?",
        description: "Find the reason for a delay",
        question: "Why is my order taking longer?",
    },
    {
        id: "payment",
        title: "Was my payment successful?",
        description: "Verify payment status",
        question: "What is my payment status?",
    },
];

export const SUPPORT_TOOL_LABELS = {
    get_order_status: "Order status lookup",
    get_delivery_eta: "Delivery ETA lookup",
    classify_order_delay: "Delay classification",
};

export const DELAY_REASON_LABELS = {
    AWAITING_PAYMENT: "Awaiting payment",

    RESTAURANT_ACCEPTANCE_PENDING:
        "Awaiting restaurant confirmation",

    RESTAURANT_ACCEPTANCE_DELAY:
        "Restaurant confirmation delayed",

    PREPARATION_IN_PROGRESS:
        "Food preparation in progress",

    PREPARATION_OVERDUE:
        "Food preparation delayed",

    DISPATCH_IN_PROGRESS:
        "Searching for a delivery rider",

    RIDER_ASSIGNMENT_DELAY:
        "Rider assignment delayed",

    RIDER_LOCATION_UNAVAILABLE:
        "Rider location unavailable",

    RIDER_OFFLINE:
        "Rider currently offline",

    AWAITING_PICKUP:
        "Awaiting food pickup",

    PICKUP_DELAY:
        "Food pickup delayed",

    OUT_FOR_DELIVERY:
        "Order out for delivery",

    DELIVERY_TAKING_LONGER:
        "Delivery taking longer than expected",

    DELIVERED: "Successfully delivered",

    CANCELLED: "Order cancelled",

    INSUFFICIENT_DATA:
        "Not enough information available",
};

export const SUPPORT_SOURCE_LABELS = {
    GEMINI_TOOL_CALL: "Gemini tool selection",
    DETERMINISTIC_FALLBACK: "Rule-based fallback",
};

export async function askSupport(
    question,
    orderId,
    signal
) {
    const normalizedQuestion = question.trim();

    if (!normalizedQuestion) {
        throw new Error("Please enter a question.");
    }

    if (normalizedQuestion.length > 2000) {
        throw new Error(
            "Question must not exceed 2000 characters."
        );
    }

    if (!orderId) {
        throw new Error("Please select an order.");
    }

    const { data } = await api.post(
        "/support/ask",
        {
            question: normalizedQuestion,
            order_id: orderId,
        },
        {
            signal,
            timeout: 60000,
        }
    );

    if (
        !data ||
        typeof data.answer !== "string" ||
        data.order_id !== orderId
    ) {
        throw new Error(
            "An invalid support response was received."
        );
    }

    return data;
}

function storageKey(userId, orderId) {
    return `tomato_support_${userId}_${orderId}`;
}

export function readConversation(userId, orderId) {
    try {
        const stored = sessionStorage.getItem(
            storageKey(userId, orderId)
        );

        const parsed = JSON.parse(stored || "[]");

        return Array.isArray(parsed)
            ? parsed.slice(-40)
            : [];
    } catch {
        return [];
    }
}

export function saveConversation(
    userId,
    orderId,
    messages
) {
    try {
        sessionStorage.setItem(
            storageKey(userId, orderId),
            JSON.stringify(messages.slice(-40))
        );
    } catch {
        // Chat remains usable if browser storage is unavailable.
    }
}

export function formatSupportTime(value) {
    if (!value) {
        return "";
    }

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) {
        return "";
    }

    return new Intl.DateTimeFormat("en-IN", {
        hour: "numeric",
        minute: "2-digit",
        hour12: true,
    }).format(date);
}