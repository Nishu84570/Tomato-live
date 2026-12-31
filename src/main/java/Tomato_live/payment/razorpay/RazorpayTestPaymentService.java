package Tomato_live.payment.razorpay;

import Tomato_live.realworld.RealWorldAccessService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

@Service
@ConditionalOnProperty(
        prefix = "tomato.razorpay",
        name = "test-enabled",
        havingValue = "true"
)
public class RazorpayTestPaymentService {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final RealWorldAccessService access;
    private final RazorpayTestClient client;
    private final boolean commerceEnabled;

    public RazorpayTestPaymentService(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            RealWorldAccessService access,
            RazorpayTestClient client,
            @Value("${tomato.real-world.commerce-enabled:false}")
            boolean commerceEnabled
    ) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.access = access;
        this.client = client;
        this.commerceEnabled = commerceEnabled;
    }

    public CheckoutResponse checkout(
            Jwt jwt,
            UUID orderId
    ) {

        requireAvailable();

        Reservation reservation = tx.execute(status -> {

            UUID customerId =
                    access.requireVerifiedCustomerForUpdate(jwt);

            OrderRow order = lockOrder(orderId, customerId);

            Optional<PaymentRow> existing =
                    findPayment(orderId, customerId);

            if (existing.isPresent()) {

                PaymentRow payment = existing.get();

                if ("CREATED".equals(payment.status())
                        && "PAYMENT_PENDING".equals(order.status())) {

                    return new Reservation(payment, false);
                }

                if ("VERIFIED".equals(payment.status())
                        && "TEST_PAYMENT_VERIFIED".equals(order.status())) {

                    return new Reservation(payment, false);
                }

                throw conflict(
                        "Payment creation is pending reconciliation"
                );
            }

            if (!"PAYMENT_PENDING".equals(order.status())) {
                throw conflict("Order is not payable");
            }

            UUID id = UUID.randomUUID();

            jdbc.update("""
                    INSERT INTO razorpay_test_payments (
                        id, order_id, customer_id, amount_paise
                    )
                    VALUES (?, ?, ?, ?)
                    """,
                    id,
                    orderId,
                    customerId,
                    order.amountPaise()
            );

            PaymentRow payment = new PaymentRow(
                    id,
                    orderId,
                    customerId,
                    order.amountPaise(),
                    "CREATING",
                    null,
                    null
            );

            return new Reservation(payment, true);
        });

        PaymentRow payment = reservation.payment();

        if (!reservation.created()) {
            return checkoutResponse(payment);
        }

        RazorpayTestClient.ProviderOrder providerOrder;

        try {

            providerOrder = client.createOrder(
                    payment.amountPaise(),
                    payment.id().toString()
            );

        } catch (RuntimeException exception) {

            markUncertain(payment.id());

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Test payment order creation requires reconciliation"
            );
        }

        try {

            PaymentRow created = tx.execute(status -> {

                int updated = jdbc.update("""
                        UPDATE razorpay_test_payments
                        SET provider_order_id = ?,
                            status = 'CREATED',
                            updated_at = clock_timestamp()
                        WHERE id = ?
                          AND status = 'CREATING'
                        """,
                        providerOrder.id(),
                        payment.id()
                );

                if (updated != 1) {
                    throw conflict("Payment reservation changed");
                }

                return new PaymentRow(
                        payment.id(),
                        payment.orderId(),
                        payment.customerId(),
                        payment.amountPaise(),
                        "CREATED",
                        providerOrder.id(),
                        null
                );
            });

            return checkoutResponse(created);

        } catch (RuntimeException exception) {

            markUncertain(payment.id());

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Test payment order requires reconciliation"
            );
        }
    }

    public VerificationResponse verify(
            Jwt jwt,
            UUID orderId,
            VerifyRequest request
    ) {

        requireAvailable();

        if (request == null
                || request.paymentId() == null
                || request.signature() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Payment verification details required"
            );
        }

        PaymentRow payment = tx.execute(status -> {

            UUID customerId =
                    access.requireVerifiedCustomerForUpdate(jwt);

            OrderRow order = lockOrder(orderId, customerId);

            PaymentRow intent = findPayment(orderId, customerId)
                    .orElseThrow(() ->
                            conflict("Payment checkout not created")
                    );

            if (!client.verifyCheckoutSignature(
                    intent.providerOrderId(),
                    request.paymentId(),
                    request.signature()
            )) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid payment signature"
                );
            }

            if ("VERIFIED".equals(intent.status())) {

                validateVerifiedReplay(
                        order,
                        intent,
                        request.paymentId()
                );

                return intent;
            }

            if (!"CREATED".equals(intent.status())
                    || !"PAYMENT_PENDING".equals(order.status())) {

                throw conflict("Payment cannot be verified");
            }

            int claimed = jdbc.update("""
                    UPDATE razorpay_test_payments
                    SET last_verification_attempt_at = clock_timestamp()
                    WHERE id = ?
                      AND status = 'CREATED'
                      AND (
                          last_verification_attempt_at IS NULL
                          OR last_verification_attempt_at
                              <= clock_timestamp() - INTERVAL '3 seconds'
                      )
                    """,
                    intent.id()
            );

            if (claimed != 1) {

                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Please wait before verifying again"
                );
            }

            return intent;
        });

        // Already verified requests are idempotent.
        if ("VERIFIED".equals(payment.status())) {
            return verifiedResponse(payment);
        }

        // External API call takes place outside the DB transaction.
        RazorpayTestClient.ProviderPayment providerPayment;

        try {

            providerPayment =
                    client.fetchPayment(request.paymentId());

        } catch (RuntimeException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to confirm test payment"
            );
        }

        if (!request.paymentId().equals(providerPayment.id())
                || !payment.providerOrderId().equals(
                        providerPayment.orderId()
                )
                || providerPayment.amount() != payment.amountPaise()
                || !"INR".equals(providerPayment.currency())
                || !Long.valueOf(0L).equals(
                        providerPayment.amountRefunded()
                )) {

            throw conflict("Provider payment details do not match");
        }

        if (!providerPayment.captured()
                || !"captured".equals(providerPayment.status())) {

            throw conflict("Test payment has not been captured");
        }

        return tx.execute(status -> {

            UUID customerId =
                    access.requireVerifiedCustomerForUpdate(jwt);

            OrderRow order = lockOrder(orderId, customerId);

            PaymentRow current = findPayment(orderId, customerId)
                    .orElseThrow(() ->
                            conflict("Payment reservation not found")
                    );

            if ("VERIFIED".equals(current.status())) {

                validateVerifiedReplay(
                        order,
                        current,
                        request.paymentId()
                );

                return verifiedResponse(current);
            }

            if (!current.id().equals(payment.id())
                    || !current.providerOrderId().equals(
                            payment.providerOrderId()
                    )
                    || current.amountPaise() != payment.amountPaise()
                    || !"CREATED".equals(current.status())
                    || !"PAYMENT_PENDING".equals(order.status())) {

                throw conflict("Payment state changed");
            }

            int paymentUpdated = jdbc.update("""
                    UPDATE razorpay_test_payments
                    SET provider_payment_id = ?,
                        status = 'VERIFIED',
                        verified_at = clock_timestamp(),
                        updated_at = clock_timestamp()
                    WHERE id = ?
                      AND status = 'CREATED'
                    """,
                    request.paymentId(),
                    current.id()
            );

            int orderUpdated = jdbc.update("""
                    UPDATE real_orders
                    SET status = 'TEST_PAYMENT_VERIFIED',
                        payment_verified_at = clock_timestamp(),
                        fulfillment_status = CASE
                            WHEN fulfillment_status = 'AWAITING_PAYMENT'
                                THEN 'PLACED'
                            ELSE fulfillment_status
                        END,
                        placed_at = CASE
                            WHEN fulfillment_status = 'AWAITING_PAYMENT'
                                THEN clock_timestamp()
                            ELSE placed_at
                        END,
                        updated_at = clock_timestamp()
                    WHERE id = ?
                      AND customer_id = ?
                      AND total_paise = ?
                      AND status = 'PAYMENT_PENDING'
                    """,
                    orderId,
                    customerId,
                    current.amountPaise()
            );

            if (paymentUpdated != 1 || orderUpdated != 1) {
                throw conflict("Payment state changed");
            }

            return new VerificationResponse(
                    orderId,
                    request.paymentId(),
                    "TEST_PAYMENT_VERIFIED",
                    true
            );
        });
    }

    private void requireAvailable() {

        if (!commerceEnabled) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Sandbox commerce is disabled"
            );
        }

        if (TransactionSynchronizationManager
                .isActualTransactionActive()) {

            throw new IllegalStateException(
                    "Provider calls must run outside database transactions"
            );
        }
    }

    private OrderRow lockOrder(UUID id, UUID customerId) {

        return jdbc.query("""
                SELECT total_paise, status
                FROM real_orders
                WHERE id = ?
                  AND customer_id = ?
                  AND environment = 'TEST'
                FOR UPDATE
                """,
                (rs, row) -> new OrderRow(
                        rs.getLong("total_paise"),
                        rs.getString("status")
                ),
                id,
                customerId
        ).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Test order not found"
                ));
    }

    private Optional<PaymentRow> findPayment(
            UUID orderId,
            UUID customerId
    ) {

        return jdbc.query("""
                SELECT id, order_id, customer_id,
                       amount_paise, status,
                       provider_order_id, provider_payment_id
                FROM razorpay_test_payments
                WHERE order_id = ?
                  AND customer_id = ?
                FOR UPDATE
                """,
                (rs, row) -> new PaymentRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("order_id", UUID.class),
                        rs.getObject("customer_id", UUID.class),
                        rs.getLong("amount_paise"),
                        rs.getString("status"),
                        rs.getString("provider_order_id"),
                        rs.getString("provider_payment_id")
                ),
                orderId,
                customerId
        ).stream().findFirst();
    }

    private void markUncertain(UUID paymentId) {

        try {

            tx.executeWithoutResult(status -> jdbc.update("""
                    UPDATE razorpay_test_payments
                    SET status = 'CREATE_UNCERTAIN',
                        updated_at = clock_timestamp()
                    WHERE id = ?
                      AND status = 'CREATING'
                    """,
                    paymentId
            ));

        } catch (RuntimeException ignored) {
            // A CREATING reservation also blocks automatic retries.
        }
    }

    private void validateVerifiedReplay(
            OrderRow order,
            PaymentRow payment,
            String paymentId
    ) {

        if (!"TEST_PAYMENT_VERIFIED".equals(order.status())
                || !paymentId.equals(payment.providerPaymentId())) {

            throw conflict("Payment has already been finalized");
        }
    }

    private CheckoutResponse checkoutResponse(PaymentRow payment) {

        return new CheckoutResponse(
                payment.orderId(),
                client.keyId(),
                payment.providerOrderId(),
                payment.amountPaise(),
                "INR",
                payment.status(),
                true
        );
    }

    private VerificationResponse verifiedResponse(
            PaymentRow payment
    ) {

        return new VerificationResponse(
                payment.orderId(),
                payment.providerPaymentId(),
                "TEST_PAYMENT_VERIFIED",
                true
        );
    }

    private ResponseStatusException conflict(String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private record OrderRow(long amountPaise, String status) {}

    private record PaymentRow(
            UUID id,
            UUID orderId,
            UUID customerId,
            long amountPaise,
            String status,
            String providerOrderId,
            String providerPaymentId
    ) {}

    private record Reservation(
            PaymentRow payment,
            boolean created
    ) {}

    public record VerifyRequest(
            String paymentId,
            String signature
    ) {}

    public record CheckoutResponse(
            UUID orderId,
            String keyId,
            String providerOrderId,
            long amountPaise,
            String currency,
            String status,
            boolean testMode
    ) {}

    public record VerificationResponse(
            UUID orderId,
            String paymentId,
            String status,
            boolean testMode
    ) {}
}
