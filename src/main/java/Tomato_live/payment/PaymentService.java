package Tomato_live.payment;

import Tomato_live.customer.CustomerProfile;
import Tomato_live.customer.CustomerProfileRepository;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.payment.dto.PaymentWebhookRequest;

import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.time.Instant;

import java.util.HexFormat;
import java.util.Map;

@Service
public class PaymentService {

    private final OrderRepository orderRepository;

    private final PaymentWebhookRepository webhookRepository;

    private final UserRepository userRepository;

    private final CustomerProfileRepository customerRepository;

    private final NotificationService notificationService;

    private final boolean evaluationEnabled;

    public PaymentService(
            OrderRepository orderRepository,
            PaymentWebhookRepository webhookRepository,
            UserRepository userRepository,
            CustomerProfileRepository customerRepository,
            NotificationService notificationService,

            @Value("${tomato.evaluation.enabled:false}")
            boolean evaluationEnabled
    ) {
        this.orderRepository = orderRepository;
        this.webhookRepository = webhookRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.notificationService = notificationService;
        this.evaluationEnabled = evaluationEnabled;
    }

    // Process an already verified payment webhook.
    // HMAC verification remains in PaymentController.

    @Transactional
    public Map<String, Object> processWebhook(
            PaymentWebhookRequest request,
            long signatureTimestamp,
            byte[] rawBody
    ) {

        if (!evaluationEnabled) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Evaluation payment provider is disabled"
            );
        }

        if (request == null

                || request.data() == null

                || request.id() == null

                || request.id().isBlank()

                || request.data().orderId() == null

                || request.data().amount() == null

                || rawBody == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid payment event"
            );
        }

        if (!"payment.succeeded".equals(request.type())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported payment event"
            );
        }

        // Lock order to prevent concurrent payment processing.

        Order order =
                orderRepository.findByIdForUpdate(
                        request.data().orderId()
                ).orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Order not found"
                        )
                );

        validateEvaluationOrder(order);

        // Explicitly reject processed event IDs.

        if (webhookRepository.existsById(request.id())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Webhook event already processed"
            );
        }

        // Payment amount must match the stored order total.

        if (order.getTotal().compareTo(
                request.data().amount()
        ) != 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Payment amount does not match order total"
            );
        }

        // Prevent payments for cancelled or already paid orders.

        if (order.getStatus() != OrderStatus.PLACED

                || order.getPaymentStatus()
                        != PaymentStatus.PENDING) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot receive another payment"
            );
        }

        String payloadHash =
                generatePayloadHash(rawBody);

        // Insert event using database-level idempotency.

        int inserted = webhookRepository.insertIfAbsent(

                request.id(),

                request.type(),

                order.getId(),

                request.data().amount(),

                payloadHash,

                signatureTimestamp,

                Instant.now()
        );

        if (inserted == 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Duplicate payment event"
            );
        }

        // Mark payment successful without skipping PLACED.

        order.markPaid();

        orderRepository.saveAndFlush(order);

        notificationService.createNotification(

                order.getCustomerId(),

                NotificationType.PAYMENT_SUCCEEDED,

                "Payment successful",

                "Your order payment has been verified.",

                order.getId(),

                "PAYMENT_SUCCEEDED:" + order.getId()
        );

        return Map.of(

                "status",
                "processed",

                "order_id",
                order.getId(),

                "payment_status",
                order.getPaymentStatus()
        );
    }

    // Restrict publicly known evaluation webhook credentials
    // to internally provisioned evaluation orders.

    private void validateEvaluationOrder(Order order) {

        User customer = userRepository.findById(
                order.getCustomerId()
        ).orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Customer not found"
                )
        );

        User restaurant = userRepository.findById(
                order.getRestaurantId()
        ).orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Restaurant not found"
                )
        );

        CustomerProfile profile =
                customerRepository.findById(customer.getId())
                        .orElse(null);

        boolean evaluationCustomer =

                customer.isEnabled()

                && "CUSTOMER".equals(
                        customer.getRole().name()
                )

                && isEvaluationEmail(customer.getEmail())

                && profile != null

                && profile.getDefaultLat() != null

                && profile.getDefaultLng() != null;

        boolean evaluationRestaurant =

                "RESTAURANT".equals(
                        restaurant.getRole().name()
                )

                && isEvaluationEmail(
                        restaurant.getEmail()
                );

        if (!evaluationCustomer || !evaluationRestaurant) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Mock payment is restricted to evaluation orders"
            );
        }
    }

    private boolean isEvaluationEmail(String email) {

        return email != null

                && email.startsWith("eval-")

                && email.endsWith("@tomato.invalid");
    }

    // Generate a fingerprint for webhook audit records.

    private String generatePayloadHash(byte[] rawBody) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(rawBody)
            );

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "Unable to generate payment payload hash",
                    exception
            );
        }
    }
}