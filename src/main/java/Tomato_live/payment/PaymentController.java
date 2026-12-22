package Tomato_live.payment;

import Tomato_live.payment.dto.PaymentWebhookRequest;

import jakarta.validation.Validator;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private static final int MAX_BODY_SIZE = 65536;

    private final WebhookSignatureVerifier signatureVerifier;

    private final PaymentService paymentService;

    private final JsonMapper jsonMapper;

    private final Validator validator;


    public PaymentController(

            WebhookSignatureVerifier signatureVerifier,

            PaymentService paymentService,

            JsonMapper jsonMapper,

            Validator validator

    ) {

        this.signatureVerifier = signatureVerifier;

        this.paymentService = paymentService;

        this.jsonMapper = jsonMapper;

        this.validator = validator;
    }


    @PostMapping(
            value = "/webhook",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<Map<String, Object>> handleWebhook(

            @RequestHeader(
                    value = "X-Signature",
                    required = false
            )
            String signature,

            @RequestBody byte[] rawBody

    ) {

        if (rawBody.length == 0
                || rawBody.length > MAX_BODY_SIZE) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid webhook body size"
            );
        }

        // Step 1: Verify signature using the original body.
        long timestamp =
                signatureVerifier.verifySignature(
                        signature,
                        rawBody
                );

        // Step 2: Deserialize only after successful verification.
        PaymentWebhookRequest request;

        try {

            request = jsonMapper.readValue(

                    rawBody,

                    PaymentWebhookRequest.class
            );

        } catch (Exception exception) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Invalid payment webhook payload"
            );
        }

        if (request == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Webhook payload is required"
            );
        }

        // Step 3: Validate individual request fields.
        var violations = validator.validate(request);

        if (!violations.isEmpty()) {

            String message = violations.stream()

                    .map(violation ->

                            violation.getPropertyPath()

                                    + ": "

                                    + violation.getMessage()
                    )

                    .collect(Collectors.joining(", "));

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    message
            );
        }

        // Step 4: Process payment inside a database transaction.
        return ResponseEntity.ok(

                paymentService.processWebhook(

                        request,

                        timestamp,

                        rawBody
                )
        );
    }
}