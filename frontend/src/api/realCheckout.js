let checkoutPromise = null;

export function validateCheckout(checkout, order) {

    if (
        checkout?.testMode !== true ||
        checkout?.orderId !== order.id ||
        checkout?.currency !== "INR" ||
        !/^rzp_test_[A-Za-z0-9]+$/.test(checkout?.keyId || "") ||
        !/^order_[A-Za-z0-9]+$/.test(checkout?.providerOrderId || "") ||
        !Number.isSafeInteger(checkout.amountPaise) ||
        checkout.amountPaise < 100 ||
        checkout.amountPaise !== order.totalPaise ||
        order.environment !== "TEST"
    ) {
        throw new Error("Unexpected sandbox checkout response.");
    }

    return checkout;
}

export function paymentProof(response, checkout) {

    if (
        response?.razorpay_order_id !== checkout.providerOrderId ||
        !/^pay_[A-Za-z0-9]+$/.test(response?.razorpay_payment_id || "") ||
        !/^[a-fA-F0-9]{64}$/.test(response?.razorpay_signature || "")
    ) {
        throw new Error(
            "Unexpected payment response. Check payment status before retrying."
        );
    }

    return {
        paymentId: response.razorpay_payment_id,
        signature: response.razorpay_signature,
    };
}

function loadCheckoutScript() {

    if (typeof window.Razorpay === "function") {
        return Promise.resolve(window.Razorpay);
    }

    if (checkoutPromise) {
        return checkoutPromise;
    }

    checkoutPromise = new Promise((resolve, reject) => {

        const script = document.createElement("script");

        script.src =
            "https://checkout.razorpay.com/v1/checkout.js";

        script.async = true;

        const fail = () => {

            clearTimeout(timeout);

            script.remove();

            reject(new Error("Payment gateway could not load."));
        };

        const timeout = setTimeout(fail, 15000);

        script.onload = () => {

            clearTimeout(timeout);

            if (typeof window.Razorpay === "function") {
                resolve(window.Razorpay);
            } else {
                fail();
            }
        };

        script.onerror = fail;

        document.head.appendChild(script);

    }).catch(error => {

        checkoutPromise = null;

        throw error;
    });

    return checkoutPromise;
}

export async function openTestCheckout(
    checkout,
    onProof,
    onInstance,
    isActive
) {

    const Razorpay = await loadCheckoutScript();

    if (!isActive()) {
        return null;
    }

    return new Promise((resolve, reject) => {

        const instance = new Razorpay({

            key: checkout.keyId,

            amount: checkout.amountPaise,

            currency: "INR",

            name: "Tomato Live",

            description: "Sandbox food order - no real charge",

            order_id: checkout.providerOrderId,

            theme: {
                color: "#dc3d35",
            },

            handler(response) {

                try {

                    const proof = paymentProof(response, checkout);

                    onProof(proof);

                    resolve(proof);

                } catch (error) {

                    reject(error);
                }
            },

            modal: {
                ondismiss() {
                    resolve(null);
                },
            },
        });

        onInstance(instance);

        instance.open();
    });
}