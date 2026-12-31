import { describe, expect, it } from "vitest";

import {
    validateCheckout,
    paymentProof,
} from "./realCheckout";

const order = {
    id: "test-order",
    environment: "TEST",
    totalPaise: 14900,
};

const checkout = {
    orderId: order.id,
    keyId: "rzp_test_ValidTestKey123",
    providerOrderId: "order_Test123",
    amountPaise: 14900,
    currency: "INR",
    testMode: true,
};

describe("Real World sandbox checkout", () => {

    it("accepts valid test checkout", () => {

        expect(validateCheckout(checkout, order))
            .toEqual(checkout);
    });

    it("rejects live API keys", () => {

        expect(() => validateCheckout({
            ...checkout,
            keyId: "rzp_live_Example",
        }, order)).toThrow();
    });

    it("rejects non-test checkout", () => {

        expect(() => validateCheckout({
            ...checkout,
            testMode: false,
        }, order)).toThrow();
    });

    it("rejects unexpected amount", () => {

        expect(() => validateCheckout({
            ...checkout,
            amountPaise: 1,
        }, order)).toThrow();
    });

    it("rejects a mismatched order reference", () => {

        expect(() => paymentProof({
            razorpay_order_id: "order_Different",
            razorpay_payment_id: "pay_Test123",
            razorpay_signature: "a".repeat(64),
        }, checkout)).toThrow();
    });

    it("extracts proof for backend verification", () => {

        expect(paymentProof({
            razorpay_order_id: checkout.providerOrderId,
            razorpay_payment_id: "pay_Test123",
            razorpay_signature: "a".repeat(64),
        }, checkout)).toEqual({
            paymentId: "pay_Test123",
            signature: "a".repeat(64),
        });
    });
});