package Tomato_live.payment.razorpay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RazorpayTestClientTest {

    private static final String KEY_ID =
            "rzp_test_UnitTest123";

    private static final String SECRET =
            "unit-test-secret-not-real-123";

    private static final String SIGNATURE =
            "5fb19d9bf6b0d023a76a14ebeb40a4861e6a3321cd060c3b3e4dcaa00b06dbca";

    private final RazorpayTestClient client =
            new RazorpayTestClient(KEY_ID, SECRET);

    @Test
    void validSignatureIsAccepted() {
        assertTrue(client.verifyCheckoutSignature(
                "order_Test123",
                "pay_Test456",
                SIGNATURE
        ));
    }

    @Test
    void modifiedPaymentIsRejected() {
        assertFalse(client.verifyCheckoutSignature(
                "order_Test123",
                "pay_Test999",
                SIGNATURE
        ));
    }

    @Test
    void modifiedOrderIsRejected() {
        assertFalse(client.verifyCheckoutSignature(
                "order_Test999",
                "pay_Test456",
                SIGNATURE
        ));
    }

    @Test
    void malformedSignatureIsRejected() {
        assertFalse(client.verifyCheckoutSignature(
                "order_Test123",
                "pay_Test456",
                "invalid"
        ));
    }

    @Test
    void wrongSecretIsRejected() {
        RazorpayTestClient other =
                new RazorpayTestClient(
                        KEY_ID,
                        "another-unit-test-secret"
                );

        assertFalse(other.verifyCheckoutSignature(
                "order_Test123",
                "pay_Test456",
                SIGNATURE
        ));
    }

    @Test
    void liveKeysAreRejected() {
        assertThrows(
                IllegalStateException.class,
                () -> new RazorpayTestClient(
                        "rzp_live_UnitTest123",
                        SECRET
                )
        );
    }

    @Test
    void invalidAmountIsRejectedBeforeNetworkRequest() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client.createOrder(0, "receipt123")
        );
    }

    @Test
    void invalidReceiptIsRejectedBeforeNetworkRequest() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client.createOrder(1000, "../invalid")
        );
    }

    @Test
    void invalidPaymentIdIsRejectedBeforeNetworkRequest() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client.fetchPayment("../invalid")
        );
    }
}
