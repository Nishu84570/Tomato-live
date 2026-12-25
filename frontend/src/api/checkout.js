import api from "./client";

export async function requestCheckoutQuote(
    items,
    latitude,
    longitude
) {

    const response = await api.post(
        "/catalog/quote",
        {
            deliveryLat: latitude,
            deliveryLng: longitude,

            items: items.map(item => ({
                menuItemId: item.id,
                quantity: item.quantity
            }))
        }
    );

    return response.data;
}

export function buildCheckoutPayload(
    quote,
    latitude,
    longitude
) {

    return {

        restaurant_id: quote.restaurantId,

        total: Number(quote.total),

        delivery_lat: latitude,

        delivery_lng: longitude,

        items: quote.items.map(item => ({
            menu_item_id: item.menuItemId,
            quantity: item.quantity
        }))
    };
}

export async function createCheckoutOrder(
    payload,
    idempotencyKey
) {

    const response = await api.post(
        "/orders",

        payload,

        {
            headers: {
                "Idempotency-Key": idempotencyKey
            }
        }
    );

    return response.data;
}

export async function getCheckoutOrder(orderId) {

    const response = await api.get(
        `/orders/${orderId}`
    );

    return response.data;
}

export async function getWalletBalance() {

    const response = await api.get("/wallet");

    return response.data;
}

export async function payWithWallet(orderId) {

    const response = await api.post(
        "/payments/wallet",

        {
            orderId
        }
    );

    return response.data;
}

export async function getWalletReceipt(orderId) {

    const response = await api.get(
        `/payments/wallet/${orderId}`
    );

    return response.data;
}

export async function cancelCheckoutOrder(orderId) {

    const response = await api.post(
        `/orders/${orderId}/status`,

        {
            status: "CANCELLED"
        }
    );

    return response.data;
}

export function formatCoins(value) {

    return new Intl.NumberFormat("en-IN", {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
    }).format(Number(value));
}