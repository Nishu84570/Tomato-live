package Tomato_live.order;

import Tomato_live.customer.CustomerProfile;
import Tomato_live.customer.CustomerProfileRepository;
import Tomato_live.dispatch.DispatchQueueService;
import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;
import Tomato_live.order.dto.CreateOrderRequest;
import Tomato_live.order.dto.OrderResponse;
import Tomato_live.restaurant.CatalogCheckoutService;
import Tomato_live.restaurant.RestaurantProfile;
import Tomato_live.restaurant.RestaurantProfileRepository;
import Tomato_live.restaurant.RestaurantSelectionService;
import Tomato_live.rider.RiderProfile;
import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;
import Tomato_live.wallet.WalletPaymentService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final RestaurantProfileRepository restaurantRepository;
    private final CustomerProfileRepository customerRepository;
    private final RiderProfileRepository riderRepository;
    private final OrderAuthorizationService authorizationService;
    private final JdbcTemplate jdbcTemplate;
    private final DispatchQueueService dispatchQueueService;
    private final CatalogCheckoutService catalogCheckoutService;
    private final WalletPaymentService walletPaymentService;
    private final NotificationService notificationService;
    private final boolean evaluationEnabled;

    public OrderService(
            OrderRepository orderRepository,
            UserRepository userRepository,
            RestaurantProfileRepository restaurantRepository,
            CustomerProfileRepository customerRepository,
            RiderProfileRepository riderRepository,
            OrderAuthorizationService authorizationService,
            JdbcTemplate jdbcTemplate,
            DispatchQueueService dispatchQueueService,
            CatalogCheckoutService catalogCheckoutService,
            WalletPaymentService walletPaymentService,
            NotificationService notificationService,
            @Value("${tomato.evaluation.enabled:false}")
            boolean evaluationEnabled
    ) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.restaurantRepository = restaurantRepository;
        this.customerRepository = customerRepository;
        this.riderRepository = riderRepository;
        this.authorizationService = authorizationService;
        this.jdbcTemplate = jdbcTemplate;
        this.dispatchQueueService = dispatchQueueService;
        this.catalogCheckoutService = catalogCheckoutService;
        this.walletPaymentService = walletPaymentService;
        this.notificationService = notificationService;
        this.evaluationEnabled = evaluationEnabled;
    }

    // =====================================================
    // CREATE IDEMPOTENT ORDER
    // =====================================================

    @Transactional
    public CreatedOrder createOrder(
            CreateOrderRequest request,
            String idempotencyKey,
            Jwt jwt
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        if (idempotencyKey == null
                || idempotencyKey.isBlank()
                || idempotencyKey.length() > 180) {

            throw badRequest("Invalid Idempotency-Key");
        }

        String key = idempotencyKey.strip();

        lockCustomer(customerId);

        Coordinates requestedLocation =
                extractRequestedLocation(request);

        String fingerprint =
                generateRequestHash(
                        request,
                        requestedLocation
                );

        var existingOrder =
                orderRepository
                        .findByCustomerIdAndIdempotencyKey(
                                customerId,
                                key
                        );

        if (existingOrder.isPresent()) {

            Order existing = existingOrder.get();

            if (!existing.getRequestHash().equals(fingerprint)) {

                throw conflict(
                        "Idempotency-Key already used with different order details"
                );
            }

            return new CreatedOrder(
                    OrderResponse.from(existing),
                    false
            );
        }

        User customer = userRepository.findById(customerId)
                .orElseThrow(() ->
                        notFound("Customer not found")
                );

        CustomerProfile customerProfile =
                customerRepository.findById(customerId)
                        .orElse(null);

        Coordinates delivery =
                resolveDeliveryLocation(
                        requestedLocation,
                        customerProfile
                );

        Order order;

        if (request.items() != null
                && !request.items().isEmpty()) {

            order = createCatalogOrder(
                    customerId,
                    request,
                    key,
                    fingerprint,
                    delivery
            );

        } else {

            if (!isEvaluationCustomer(
                    customer,
                    customerProfile
            )) {

                throw badRequest(
                        "At least one food item is required"
                );
            }

            order = createEvaluationOrder(
                    customerId,
                    request,
                    key,
                    fingerprint,
                    delivery
            );
        }

        notifyOrder(
                order,
                NotificationType.ORDER_PLACED
        );

        return new CreatedOrder(
                OrderResponse.from(order),
                true
        );
    }

    // =====================================================
    // CATALOGUE CHECKOUT
    // =====================================================

    private Order createCatalogOrder(
            UUID customerId,
            CreateOrderRequest request,
            String idempotencyKey,
            String requestHash,
            Coordinates delivery
    ) {
        if (request.items() == null
                || request.items().isEmpty()
                || request.items().size() > 50) {

            throw badRequest(
                    "Provide between 1 and 50 food items"
            );
        }

        List<RestaurantSelectionService.RequestedItem> requestedItems =
                request.items()
                        .stream()
                        .map(item -> {

                            if (item == null
                                    || item.menuItemId() == null
                                    || item.quantity() == null
                                    || item.quantity() < 1
                                    || item.quantity() > 50) {

                                throw badRequest(
                                        "Invalid food item"
                                );
                            }

                            return new RestaurantSelectionService.RequestedItem(
                                    item.menuItemId(),
                                    item.quantity()
                            );
                        })
                        .toList();

        RestaurantSelectionService.RestaurantQuote quote =
                catalogCheckoutService.confirmQuote(
                        request.restaurantId(),
                        requestedItems,
                        delivery.lat(),
                        delivery.lng(),
                        request.total()
                );

        String description =
                catalogCheckoutService
                        .buildOrderDescription(quote);

        Order order = new Order(
                customerId,
                quote.restaurantId(),
                quote.total(),
                description,
                idempotencyKey,
                requestHash,
                quote.pickupLat(),
                quote.pickupLng(),
                delivery.lat(),
                delivery.lng(),
                quote.autoManaged()
        );

        Order savedOrder =
                orderRepository.saveAndFlush(order);

        catalogCheckoutService.saveOrderSnapshots(
                savedOrder.getId(),
                quote
        );

        return savedOrder;
    }

    // =====================================================
    // COMPETITION EVALUATION CHECKOUT
    // =====================================================

    private Order createEvaluationOrder(
            UUID customerId,
            CreateOrderRequest request,
            String idempotencyKey,
            String requestHash,
            Coordinates delivery
    ) {
        if (request.restaurantId() == null) {

            throw badRequest(
                    "Restaurant ID is required"
            );
        }

        RestaurantProfile restaurant =
                restaurantRepository
                        .findById(request.restaurantId())
                        .orElseThrow(() ->
                                notFound("Restaurant not found")
                        );

        if (!restaurant.isAcceptingOrders()) {

            throw conflict(
                    "Restaurant is not accepting orders"
            );
        }

        Boolean activeRestaurant =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM users
                            WHERE id = ?
                              AND role = 'RESTAURANT'
                              AND enabled = TRUE
                        )
                        """,
                        Boolean.class,
                        request.restaurantId()
                );

        if (!Boolean.TRUE.equals(activeRestaurant)) {

            throw conflict(
                    "Restaurant account is unavailable"
            );
        }

        BigDecimal total =
                validateOrderTotal(request.total());

        String description =
                request.description();

        if (description == null
                || description.isBlank()) {

            description = "Evaluation order";
        }

        if (description.length() > 500) {

            throw badRequest(
                    "Order description is too long"
            );
        }

        Order order = new Order(
                customerId,
                request.restaurantId(),
                total,
                description,
                idempotencyKey,
                requestHash,
                restaurant.getLat(),
                restaurant.getLng(),
                delivery.lat(),
                delivery.lng(),
                restaurant.isAutoManaged()
        );

        return orderRepository.saveAndFlush(order);
    }

    // =====================================================
    // GET ORDER DETAILS
    // =====================================================

    @Transactional(readOnly = true)
    public OrderResponse getOrder(
            UUID orderId,
            Jwt jwt
    ) {
        Order order =
                orderRepository.findById(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        authorizationService.validateReadAccess(
                order,
                jwt
        );

        return OrderResponse.from(order);
    }

    // =====================================================
    // UPDATE ORDER STATUS
    // =====================================================

    @Transactional
    public OrderResponse updateStatus(
            UUID orderId,
            OrderStatus nextStatus,
            Jwt jwt
    ) {
        if (nextStatus == null) {

            throw badRequest(
                    "Order status is required"
            );
        }

        Order order =
                orderRepository
                        .findByIdForUpdate(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        authorizationService.validateStatusUpdate(
                order,
                nextStatus,
                jwt
        );

        if (order.getStatus() == nextStatus) {

            throw conflict(
                    "Order is already in the requested state"
            );
        }

        // Require customer confirmation for simulated
        // demo deliveries. Ordinary evaluation deliveries
        // retain the existing API lifecycle.

        if (nextStatus == OrderStatus.DELIVERED
                && order.getStatus() == OrderStatus.PICKED_UP) {

            validateDeliveryConfirmation(order);
        }

        try {

            order.transitionTo(nextStatus);

            if (nextStatus == OrderStatus.CANCELLED) {

                walletPaymentService
                        .refundCancelledOrder(order);
            }

            if (nextStatus == OrderStatus.ACCEPTED) {

                scheduleKitchenPreparation(order);
            }

            if (nextStatus == OrderStatus.READY) {

                // Dispatch remains asynchronous.

                dispatchQueueService.enqueue(
                        order.getId()
                );
            }

            if (nextStatus == OrderStatus.DELIVERED) {

                releaseRiderCapacity(order);
            }

        } catch (IllegalStateException exception) {

            throw conflict(exception.getMessage());
        }

        Order savedOrder =
                orderRepository.saveAndFlush(order);

        NotificationType notificationType =
                switch (nextStatus) {

                    case ACCEPTED ->
                            NotificationType.RESTAURANT_ACCEPTED;

                    case READY ->
                            NotificationType.FOOD_READY;

                    case PICKED_UP ->
                            NotificationType.ORDER_PICKED_UP;

                    case DELIVERED ->
                            NotificationType.ORDER_DELIVERED;

                    case CANCELLED ->
                            NotificationType.ORDER_CANCELLED;

                    default -> throw new IllegalStateException(
                            "Unexpected order status"
                    );
                };

        notifyOrder(
                savedOrder,
                notificationType
        );

        return OrderResponse.from(savedOrder);
    }

    // =====================================================
    // EXPIRE UNCONFIRMED DEMO DELIVERY

    @Transactional
    public boolean expireUnconfirmedDelivery(UUID orderId) {

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElse(null);

        if (order == null
                || !order.isAutoManaged()
                || order.getStatus() != OrderStatus.PICKED_UP
                || order.getPaymentStatus() != PaymentStatus.SUCCEEDED
                || order.getRiderId() == null) {
            return false;
        }

        // Same order lock as OTP verification.
        // Only one terminal outcome can succeed.
        int expired = jdbcTemplate.update(
                """
                UPDATE delivery_confirmations dc
                SET expired_at = clock_timestamp()
                FROM users rider, users restaurant
                WHERE dc.order_id = ?
                  AND dc.rider_id = ?
                  AND dc.verified_at IS NULL
                  AND dc.expired_at IS NULL
                  AND dc.expires_at <= clock_timestamp()
                  AND rider.id = dc.rider_id
                  AND rider.role = 'RIDER'
                  AND rider.email LIKE 'demo-rider-%@tomato.invalid'
                  AND restaurant.id = ?
                  AND restaurant.role = 'RESTAURANT'
                  AND restaurant.email LIKE 'demo-restaurant-%@tomato.invalid'
                """,
                order.getId(),
                order.getRiderId(),
                order.getRestaurantId()
        );

        if (expired != 1) {
            return false;
        }

        order.cancelUnconfirmedDemoDelivery();

        releaseRiderCapacity(order);

        Order saved = orderRepository.saveAndFlush(order);

        // Intentionally do not invoke refundCancelledOrder.
        // The simulated payment remains SUCCEEDED.

        notificationService.createNotification(
                saved.getCustomerId(),
                NotificationType.ORDER_CANCELLED,
                "Delivery confirmation expired",
                "Order cancelled because delivery was not confirmed within 10 minutes. No simulated payment refund was issued.",
                saved.getId(),
                "ORDER_CANCELLED:" + saved.getId()
        );

        return true;
    }

    // =====================================================
    // DEMO DELIVERY OTP GUARD
    // =====================================================

    private void validateDeliveryConfirmation(
            Order order
    ) {

        if (!order.isAutoManaged()
                || order.getRiderId() == null) {

            return;
        }

        Boolean confirmationRequired =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM orders o
                            JOIN users rider
                                ON rider.id = o.rider_id
                            JOIN users restaurant
                                ON restaurant.id = o.restaurant_id
                            WHERE o.id = ?
                              AND o.auto_managed = TRUE
                              AND rider.role = 'RIDER'
                              AND rider.email LIKE
                                  'demo-rider-%@tomato.invalid'
                              AND restaurant.role = 'RESTAURANT'
                              AND restaurant.email LIKE
                                  'demo-restaurant-%@tomato.invalid'
                        )
                        """,
                        Boolean.class,
                        order.getId()
                );

        if (!Boolean.TRUE.equals(confirmationRequired)) {

            return;
        }

        Boolean verified =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM delivery_confirmations
                            WHERE order_id = ?
                              AND rider_id = ?
                              AND verified_at IS NOT NULL
                        )
                        """,
                        Boolean.class,
                        order.getId(),
                        order.getRiderId()
                );

        if (!Boolean.TRUE.equals(verified)) {

            throw conflict(
                    "Delivery OTP verification is required"
            );
        }
    }

    // =====================================================
    // CUSTOMER NOTIFICATION
    // =====================================================

    private void notifyOrder(
            Order order,
            NotificationType type
    ) {
        notificationService.createNotification(
                order.getCustomerId(),
                type,
                type.name().replace('_', ' '),
                "Order status: " + order.getStatus().name(),
                order.getId(),
                type.name() + ":" + order.getId()
        );
    }

    // =====================================================
    // KITCHEN PREPARATION
    // =====================================================

    private void scheduleKitchenPreparation(
            Order order
    ) {
        RestaurantProfile restaurant =
                restaurantRepository
                        .findById(order.getRestaurantId())
                        .orElseThrow(() ->
                                notFound("Restaurant not found")
                        );

        Integer plannedPreparationSeconds =
                jdbcTemplate.queryForObject(
                        """
                        SELECT planned_preparation_seconds
                        FROM orders
                        WHERE id = ?
                        """,
                        Integer.class,
                        order.getId()
                );

        int preparationSeconds =
                plannedPreparationSeconds != null

                        ? Math.max(
                                5,
                                plannedPreparationSeconds
                        )

                        : Math.max(
                                5,
                                restaurant.getDefaultPrepSeconds()
                        );

        order.schedulePreparation(
                Instant.now().plusSeconds(
                        preparationSeconds
                )
        );
    }

    // =====================================================
    // RELEASE RIDER CAPACITY
    // =====================================================

    private void releaseRiderCapacity(
            Order order
    ) {
        if (order.getRiderId() == null) {

            throw conflict(
                    "Order does not have an assigned rider"
            );
        }

        RiderProfile rider =
                riderRepository
                        .findByIdForUpdate(order.getRiderId())
                        .orElseThrow(() ->
                                notFound("Assigned rider not found")
                        );

        rider.releaseSlot();
    }

    // =====================================================
    // ORDER HISTORY
    // =====================================================

    @Transactional(readOnly = true)
    public Page<OrderResponse> getOrderHistory(
            Jwt jwt,
            int page,
            int size
    ) {
        UUID customerId =
                authorizationService.requireCustomer(jwt);

        if (page < 0 || size < 1 || size > 100) {

            throw badRequest(
                    "Invalid pagination parameters"
            );
        }

        return orderRepository
                .findByCustomerIdAndHiddenAtIsNullOrderByCreatedAtDesc(
                        customerId,
                        PageRequest.of(page, size)
                )
                .map(OrderResponse::from);
    }

    // =====================================================
    // HIDE COMPLETED ORDER
    // =====================================================

    @Transactional
    public void hideOrder(
            UUID orderId,
            Jwt jwt
    ) {
        Order order =
                orderRepository
                        .findByIdForUpdate(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        authorizationService.validateHistoryAccess(
                order,
                jwt
        );

        try {

            order.hideFromHistory();

        } catch (IllegalStateException exception) {

            throw conflict(exception.getMessage());
        }
    }

    // =====================================================
    // CUSTOMER DATABASE LOCK
    // =====================================================

    private void lockCustomer(
            UUID customerId
    ) {

        List<UUID> lockedCustomers =
                jdbcTemplate.query(
                        """
                        SELECT id
                        FROM users
                        WHERE id = ?
                          AND role = 'CUSTOMER'
                          AND enabled = TRUE
                        FOR UPDATE
                        """,
                        (rs, rowNum) ->
                                rs.getObject(
                                        "id",
                                        UUID.class
                                ),
                        customerId
                );

        if (lockedCustomers.isEmpty()) {

            throw forbidden(
                    "Customer account is unavailable"
            );
        }
    }

    // =====================================================
    // EVALUATION CUSTOMER VERIFICATION
    // =====================================================

    private boolean isEvaluationCustomer(
            User customer,
            CustomerProfile profile
    ) {
        return evaluationEnabled
                && customer.getEmail().startsWith("eval-")
                && customer.getEmail().endsWith("@tomato.invalid")
                && profile != null
                && profile.getDefaultLat() != null
                && profile.getDefaultLng() != null;
    }

    // =====================================================
    // ORDER TOTAL VALIDATION
    // =====================================================

    private BigDecimal validateOrderTotal(
            BigDecimal total
    ) {

        if (total == null
                || total.signum() <= 0) {

            throw badRequest(
                    "A positive order total is required"
            );
        }

        try {

            total = total.setScale(
                    2,
                    RoundingMode.UNNECESSARY
            );

        } catch (ArithmeticException exception) {

            throw badRequest(
                    "Order total can have at most two decimal places"
            );
        }

        if (total.compareTo(
                new BigDecimal("9999999999.99")
        ) > 0) {

            throw badRequest(
                    "Order total exceeds supported limit"
            );
        }

        return total;
    }

    // =====================================================
    // RESOLVE DELIVERY LOCATION
    // =====================================================

    private Coordinates resolveDeliveryLocation(
            Coordinates requestedLocation,
            CustomerProfile profile
    ) {
        Coordinates delivery =
                requestedLocation;

        if (delivery.lat() == null) {

            if (profile == null
                    || profile.getDefaultLat() == null
                    || profile.getDefaultLng() == null) {

                throw badRequest(
                        "Delivery coordinates are required"
                );
            }

            delivery = new Coordinates(
                    profile.getDefaultLat(),
                    profile.getDefaultLng()
            );
        }

        validateCoordinates(delivery);

        return delivery;
    }

    private Coordinates extractRequestedLocation(
            CreateOrderRequest request
    ) {

        Double lat = request.deliveryLat();
        Double lng = request.deliveryLng();

        if ((lat == null) != (lng == null)) {

            throw badRequest(
                    "Both latitude and longitude are required"
            );
        }

        if (request.delivery() != null) {

            Double nestedLat =
                    request.delivery().lat();

            Double nestedLng =
                    request.delivery().lng();

            validateCoordinates(
                    new Coordinates(
                            nestedLat,
                            nestedLng
                    )
            );

            if (lat != null
                    && (!Objects.equals(lat, nestedLat)
                    || !Objects.equals(lng, nestedLng))) {

                throw badRequest(
                        "Conflicting delivery coordinates"
                );
            }

            lat = nestedLat;
            lng = nestedLng;
        }

        Coordinates result =
                new Coordinates(lat, lng);

        if (lat != null || lng != null) {

            validateCoordinates(result);
        }

        return result;
    }

    private void validateCoordinates(
            Coordinates coordinates
    ) {

        if (coordinates.lat() == null
                || coordinates.lng() == null
                || !Double.isFinite(coordinates.lat())
                || !Double.isFinite(coordinates.lng())
                || Math.abs(coordinates.lat()) > 90
                || Math.abs(coordinates.lng()) > 180) {

            throw badRequest(
                    "Invalid delivery coordinates"
            );
        }
    }

    // =====================================================
    // IDEMPOTENCY MESSAGE FINGERPRINT
    // =====================================================

    private String generateRequestHash(
            CreateOrderRequest request,
            Coordinates coordinates
    ) {

        StringBuilder canonical =
                new StringBuilder();

        appendField(
                canonical,
                request.restaurantId()
        );

        appendField(
                canonical,
                request.total() == null

                        ? null

                        : request.total()
                                .stripTrailingZeros()
                                .toPlainString()
        );

        appendField(
                canonical,
                request.description()
        );

        appendField(
                canonical,
                coordinates.lat()
        );

        appendField(
                canonical,
                coordinates.lng()
        );

        List<CreateOrderRequest.ItemRequest> items =
                request.items() == null

                        ? List.of()

                        : request.items();

        appendField(
                canonical,
                items.size()
        );

        for (CreateOrderRequest.ItemRequest item : items) {

            if (item == null) {

                throw badRequest(
                        "Invalid order item"
                );
            }

            appendField(
                    canonical,
                    item.menuItemId()
            );

            appendField(
                    canonical,
                    item.quantity()
            );
        }

        try {

            MessageDigest digest =
                    MessageDigest.getInstance(
                            "SHA-256"
                    );

            byte[] hash =
                    digest.digest(
                            canonical.toString()
                                    .getBytes(
                                            StandardCharsets.UTF_8
                                    )
                    );

            return HexFormat.of()
                    .formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 is unavailable",
                    exception
            );
        }
    }

    private void appendField(
            StringBuilder canonical,
            Object value
    ) {
        if (value == null) {

            canonical.append("-1:");

            return;
        }

        String text = value.toString();

        canonical.append(text.length())
                .append(':')
                .append(text);
    }

    // =====================================================
    // EXCEPTION HELPERS
    // =====================================================

    private ResponseStatusException badRequest(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private ResponseStatusException notFound(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    private ResponseStatusException forbidden(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                message
        );
    }

    private ResponseStatusException conflict(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private record Coordinates(
            Double lat,
            Double lng
    ) {
    }

    public record CreatedOrder(
            OrderResponse order,
            boolean created
    ) {
    }
}