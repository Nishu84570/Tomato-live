package Tomato_live.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

@Service
public class WebhookSignatureVerifier {

    private static final String ALGORITHM = "HmacSHA256";

    private static final long TOLERANCE_SECONDS = 300;

    private final String webhookSecret;

    public WebhookSignatureVerifier(

            @Value("${tomato.payment.webhook-secret:}")
            String webhookSecret

    ) {

        this.webhookSecret = webhookSecret;
    }

    public long verifySignature(
            String signatureHeader,
            byte[] rawBody
    ) {

        if (webhookSecret.isBlank()) {

            throw new ResponseStatusException(

                    HttpStatus.SERVICE_UNAVAILABLE,

                    "Payment webhook is not configured"
            );
        }

        if (signatureHeader == null
                || signatureHeader.isBlank()) {

            throw invalidSignature();
        }

        String timestampValue = null;

        String signatureValue = null;

        for (String part : signatureHeader.split(",")) {

            String value = part.strip();

            if (value.startsWith("t=")) {

                if (timestampValue != null) {

                    throw invalidSignature();
                }

                timestampValue = value.substring(2);

            } else if (value.startsWith("v1=")) {

                if (signatureValue != null) {

                    throw invalidSignature();
                }

                signatureValue = value.substring(3);
            }
        }

        if (timestampValue == null
                || signatureValue == null

                || !timestampValue.matches("[0-9]{1,19}")

                || !signatureValue.matches("[0-9a-fA-F]{64}")) {

            throw invalidSignature();
        }

        long timestamp;

        try {

            timestamp = Long.parseLong(timestampValue);

        } catch (NumberFormatException exception) {

            throw invalidSignature();
        }

        long now = Instant.now().getEpochSecond();

        if (timestamp < now - TOLERANCE_SECONDS

                || timestamp > now + TOLERANCE_SECONDS) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Webhook timestamp is outside the allowed window"
            );
        }

        byte[] expectedSignature;

        try {

            SecretKeySpec secretKey = new SecretKeySpec(

                    webhookSecret.getBytes(StandardCharsets.UTF_8),

                    ALGORITHM
            );

            Mac mac = Mac.getInstance(ALGORITHM);

            mac.init(secretKey);

            // Sign timestamp + "." + original request body.
            mac.update(
                    (timestampValue + ".")
                            .getBytes(StandardCharsets.UTF_8)
            );

            expectedSignature = mac.doFinal(rawBody);

        } catch (GeneralSecurityException exception) {

            throw new IllegalStateException(

                    "Unable to verify webhook signature",

                    exception
            );
        }

        byte[] receivedSignature =
                HexFormat.of().parseHex(signatureValue);

        if (!MessageDigest.isEqual(
                expectedSignature,
                receivedSignature
        )) {

            throw invalidSignature();
        }

        return timestamp;
    }

    private ResponseStatusException invalidSignature() {

        return new ResponseStatusException(

                HttpStatus.UNAUTHORIZED,

                "Invalid payment webhook signature"
        );
    }
}