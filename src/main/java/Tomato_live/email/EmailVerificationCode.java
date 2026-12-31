package Tomato_live.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Component
public class EmailVerificationCode {

    private final byte[] secret;

    public EmailVerificationCode(
            @Value("#{${tomato.email.verification-enabled:false} or ${tomato.email.password-reset-enabled:false}}")
            boolean enabled,

            @Value("${tomato.email.enabled:false}")
            boolean emailEnabled,

            @Value("${tomato.email.verification-secret:}")
            String configuredSecret
    ) {

        if (!enabled) {
            this.secret = new byte[0];
            return;
        }

        if (!emailEnabled || configuredSecret.isBlank()) {

            throw new IllegalStateException(
                    "Email verification requires enabled email and a secret"
            );
        }

        this.secret = Base64.getDecoder()
                .decode(configuredSecret);

        if (secret.length < 32) {

            throw new IllegalArgumentException(
                    "Email verification secret must contain at least 32 bytes"
            );
        }
    }

    public String generate(
            UUID challengeId,
            UUID userId
    ) {

        return generateForPurpose(
                "email-verification",
                challengeId,
                userId
        );
    }

    public String generateReset(
            UUID challengeId,
            UUID userId
    ) {

        return generateForPurpose(
                "password-reset",
                challengeId,
                userId
        );
    }

    public boolean matchesReset(
            UUID challengeId,
            UUID userId,
            String suppliedCode
    ) {

        if (suppliedCode == null
                || !suppliedCode.matches("[0-9]{6}")) {
            return false;
        }

        return MessageDigest.isEqual(
                generateReset(challengeId, userId)
                        .getBytes(StandardCharsets.US_ASCII),
                suppliedCode.getBytes(StandardCharsets.US_ASCII)
        );
    }

    private String generateForPurpose(
            String purpose,
            UUID challengeId,
            UUID userId
    ) {

        if (secret.length == 0) {
            throw new IllegalStateException(
                    "Email verification is disabled"
            );
        }

        try {

            Mac mac = Mac.getInstance("HmacSHA256");

            mac.init(new SecretKeySpec(
                    secret,
                    "HmacSHA256"
            ));

            byte[] digest = mac.doFinal(
                    (purpose + ":v1:"
                            + challengeId
                            + ":"
                            + userId)
                            .getBytes(StandardCharsets.UTF_8)
            );

            int value = ByteBuffer.wrap(digest)
                    .getInt() & Integer.MAX_VALUE;

            return String.format(
                    Locale.ROOT,
                    "%06d",
                    value % 1000000
            );

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to create verification code",
                    exception
            );
        }
    }

    public boolean matches(
            UUID challengeId,
            UUID userId,
            String suppliedCode
    ) {

        if (suppliedCode == null
                || !suppliedCode.matches("[0-9]{6}")) {

            return false;
        }

        return MessageDigest.isEqual(
                generate(challengeId, userId)
                        .getBytes(StandardCharsets.US_ASCII),

                suppliedCode.getBytes(StandardCharsets.US_ASCII)
        );
    }
}