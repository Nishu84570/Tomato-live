package Tomato_live.payment.razorpay;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;

@Component
@ConditionalOnProperty(
        prefix = "tomato.razorpay",
        name = "test-enabled",
        havingValue = "true"
)
public class RazorpayTestClient {

    private final String keyId;
    private final String keySecret;
    private final RestClient client;

    public RazorpayTestClient(
            @Value("${tomato.razorpay.test-key-id:}")
            String keyId,
            @Value("${tomato.razorpay.test-key-secret:}")
            String keySecret
    ) {
        if (keyId == null
                || !keyId.matches("rzp_test_[A-Za-z0-9]+")) {
            throw new IllegalStateException(
                    "Valid Razorpay test key required"
            );
        }

        if (keySecret == null
                || !keySecret.matches("[\\x21-\\x7E]{12,256}")) {
            throw new IllegalStateException(
                    "Invalid Razorpay test key secret"
            );
        }

        this.keyId = keyId;
        this.keySecret = keySecret;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(httpClient);

        factory.setReadTimeout(Duration.ofSeconds(10));

        this.client = RestClient.builder()
                .baseUrl("https://api.razorpay.com/v1")
                .requestFactory(factory)
                .defaultHeaders(headers ->
                        headers.setBasicAuth(
                                keyId,
                                keySecret,
                                StandardCharsets.UTF_8
                        )
                )
                .build();
    }

    public String keyId() {
        return keyId;
    }

    public ProviderOrder createOrder(
            long amountPaise,
            String receipt
    ) {
        if (amountPaise < 100 || amountPaise > 1000000) {
            throw new IllegalArgumentException(
                    "Invalid test payment amount"
            );
        }

        if (receipt == null
                || !receipt.matches("[A-Za-z0-9_-]{1,40}")) {
            throw new IllegalArgumentException(
                    "Invalid payment receipt"
            );
        }

        try {
            ProviderOrder result = client.post()
                    .uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "amount", amountPaise,
                            "currency", "INR",
                            "receipt", receipt,
                            "partial_payment", false
                    ))
                    .retrieve()
                    .body(ProviderOrder.class);

            if (result == null
                    || !validOrderId(result.id())
                    || result.amount() != amountPaise
                    || !"INR".equals(result.currency())
                    || !receipt.equals(result.receipt())
                    || !"created".equals(result.status())) {
                throw new IllegalStateException(
                        "Unexpected Razorpay test order response"
                );
            }

            return result;

        } catch (RestClientException exception) {
            throw new IllegalStateException(
                    "Razorpay test order request failed"
            );
        }
    }

    public ProviderPayment fetchPayment(String paymentId) {

        if (!validPaymentId(paymentId)) {
            throw new IllegalArgumentException(
                    "Invalid provider payment ID"
            );
        }

        try {
            ProviderPayment payment = client.get()
                    .uri("/payments/{id}", paymentId)
                    .retrieve()
                    .body(ProviderPayment.class);

            if (payment == null
                    || !paymentId.equals(payment.id())) {
                throw new IllegalStateException(
                        "Unexpected Razorpay payment response"
                );
            }

            return payment;

        } catch (RestClientException exception) {
            throw new IllegalStateException(
                    "Razorpay test payment lookup failed"
            );
        }
    }

    public boolean verifyCheckoutSignature(
            String storedProviderOrderId,
            String paymentId,
            String signature
    ) {
        if (!validOrderId(storedProviderOrderId)
                || !validPaymentId(paymentId)
                || signature == null
                || !signature.matches("[0-9a-fA-F]{64}")) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    keySecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            ));

            byte[] expected = mac.doFinal(
                    (storedProviderOrderId + "|" + paymentId)
                            .getBytes(StandardCharsets.UTF_8)
            );

            byte[] received = HexFormat.of().parseHex(signature);

            return MessageDigest.isEqual(expected, received);

        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Payment signature verification unavailable"
            );
        }
    }

    private static boolean validOrderId(String id) {
        return id != null
                && id.matches("order_[A-Za-z0-9]{1,64}");
    }

    private static boolean validPaymentId(String id) {
        return id != null
                && id.matches("pay_[A-Za-z0-9]{1,64}");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProviderOrder(
            String id,
            long amount,
            String currency,
            String status,
            String receipt
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProviderPayment(
            String id,
            @JsonProperty("order_id") String orderId,
            long amount,
            String currency,
            String status,
            boolean captured,
            @JsonProperty("amount_refunded") Long amountRefunded
    ) {}
}
