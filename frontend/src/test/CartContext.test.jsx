import {
    describe,
    it,
    expect,
    vi,
    beforeEach,
} from "vitest";

import {
    renderHook,
    act,
} from "@testing-library/react";

import {
    CartProvider,
    useCart,
} from "../context/CartContext";

import {
    useAuth,
} from "../context/AuthContext";

vi.mock("../context/AuthContext", () => ({
    useAuth: vi.fn(),
}));

const CUSTOMER_ONE = {
    id: "11111111-1111-4111-8111-111111111111",

    name: "Customer One",

    email: "customer1@example.test",

    role: "CUSTOMER",
};

const CUSTOMER_TWO = {
    id: "22222222-2222-4222-8222-222222222222",

    name: "Customer Two",

    email: "customer2@example.test",

    role: "CUSTOMER",
};

const RESTAURANT_ID =
    "33333333-3333-4333-8333-333333333333";

const FOOD_ONE = {
    id: "44444444-4444-4444-8444-444444444444",

    restaurantId: RESTAURANT_ID,

    restaurantName: "Test Kitchen",

    foodKey: "paneer-tikka",

    name: "Paneer Tikka",

    description: "Grilled paneer",

    category: "Starters",

    price: 180,

    preparationSeconds: 600,

    vegetarian: true,

    imageUrl: null,
};

const FOOD_TWO = {
    id: "55555555-5555-4555-8555-555555555555",

    restaurantId: RESTAURANT_ID,

    restaurantName: "Test Kitchen",

    foodKey: "veg-biryani",

    name: "Veg Biryani",

    description: "Rice and vegetables",

    category: "Main course",

    price: 220,

    preparationSeconds: 900,

    vegetarian: true,

    imageUrl: null,
};

function setCustomer(user) {
    vi.mocked(useAuth).mockReturnValue({
        user,

        loading: false,
    });
}

function wrapper({ children }) {
    return (
        <CartProvider>
            {children}
        </CartProvider>
    );
}

describe("CartContext", () => {
    beforeEach(() => {
        sessionStorage.clear();

        setCustomer(CUSTOMER_ONE);
    });

    it("starts with an empty cart", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        expect(
            result.current.cartCount
        ).toBe(0);

        expect(
            result.current.cartTotal
        ).toBe(0);
    });

    it("adds a food item to the cart", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.addItem(FOOD_ONE);
        });

        expect(
            result.current.cartCount
        ).toBe(1);

        expect(
            result.current.cartTotal
        ).toBe(180);
    });

    it("increments quantity when adding the same food twice", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.addItem(FOOD_ONE);

            result.current.addItem(FOOD_ONE);
        });

        expect(
            result.current.cartCount
        ).toBe(2);

        expect(
            result.current.cartTotal
        ).toBe(360);
    });

    it("calculates total for different food items", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.addItem(FOOD_ONE);

            result.current.addItem(FOOD_TWO);
        });

        expect(
            result.current.cartCount
        ).toBe(2);

        expect(
            result.current.cartTotal
        ).toBe(400);
    });

    it("removes one quantity from the cart", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.addItem(FOOD_ONE);

            result.current.addItem(FOOD_ONE);
        });

        act(() => {
            result.current.removeItem(
                FOOD_ONE.id
            );
        });

        expect(
            result.current.cartCount
        ).toBe(1);

        expect(
            result.current.cartTotal
        ).toBe(180);
    });

    it("deletes the entire quantity of a food item", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.addItem(FOOD_ONE);

            result.current.addItem(FOOD_ONE);

            result.current.addItem(FOOD_TWO);
        });

        act(() => {
            result.current.deleteItem(
                FOOD_ONE.id
            );
        });

        expect(
            result.current.cartCount
        ).toBe(1);

        expect(
            result.current.cartTotal
        ).toBe(220);
    });

    it("does not produce negative quantity for an empty cart", () => {
        const { result } = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            result.current.removeItem(
                FOOD_ONE.id
            );
        });

        expect(
            result.current.cartCount
        ).toBe(0);

        expect(
            result.current.cartTotal
        ).toBe(0);
    });

    it("restores the cart from browser session storage", () => {
        const first = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            first.result.current.addItem(
                FOOD_ONE
            );
        });

        first.unmount();

        const second = renderHook(
            () => useCart(),
            { wrapper }
        );

        expect(
            second.result.current.cartCount
        ).toBe(1);

        expect(
            second.result.current.cartTotal
        ).toBe(180);
    });

    it("isolates carts belonging to different customers", () => {
        const first = renderHook(
            () => useCart(),
            { wrapper }
        );

        act(() => {
            first.result.current.addItem(
                FOOD_ONE
            );
        });

        first.unmount();

        setCustomer(CUSTOMER_TWO);

        const second = renderHook(
            () => useCart(),
            { wrapper }
        );

        expect(
            second.result.current.cartCount
        ).toBe(0);

        expect(
            second.result.current.cartTotal
        ).toBe(0);

        act(() => {
            second.result.current.addItem(
                FOOD_TWO
            );
        });

        second.unmount();

        setCustomer(CUSTOMER_ONE);

        const restored = renderHook(
            () => useCart(),
            { wrapper }
        );

        expect(
            restored.result.current.cartCount
        ).toBe(1);

        expect(
            restored.result.current.cartTotal
        ).toBe(180);
    });
});