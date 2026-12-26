package Tomato_live.order;

import Tomato_live.security.JwtService;
import Tomato_live.user.Role;
import Tomato_live.user.User;
import Tomato_live.user.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

@Service
public class DeliveryConfirmationService {

    private final JdbcTemplate jdbc;
    private final OrderRepository orderRepository;
    private final OrderAuthorizationService authorizationService;
    private final OrderService orderService;
    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final JwtDecoder jwtDecoder;

    private final SecureRandom random =
            new SecureRandom();

    public DeliveryConfirmationService(
            JdbcTemplate jdbc,
            OrderRepository orderRepository,
            OrderAuthorizationService authorizationService,
            OrderService orderService,
            UserRepository userRepository,
            JwtService jwtService,
            JwtDecoder jwtDecoder
    ) {
        this.jdbc = jdbc;
        this.orderRepository = orderRepository;
        this.authorizationService = authorizationService;
        this.orderService = orderService;
        this.userRepository = userRepository;
        this.jwtService = jwtService;
        this.jwtDecoder = jwtDecoder;
    }

    // =====================================================
    // REGISTER SIMULATED RIDER ARRIVAL
    // =====================================================

    @Transactional
    public void markArrived(
            UUID orderId,
            UUID riderId
    ) {
        Order order =
                findLockedOrder(orderId);

        if (riderId == null
                || !Objects.equals(
                        order.getRiderId(),
                        riderId
                )) {

            throw forbidden(
                    "Rider is not assigned to this order"
            );
        }

        if (order.getStatus() == OrderStatus.DELIVERED) {

            return;
        }

        if (order.getStatus() != OrderStatus.PICKED_UP) {

            throw conflict(
                    "Order is not out for delivery"
            );
        }

        if (!requiresDemoConfirmation(order)) {

            throw conflict(
                    "Delivery confirmation is not enabled for this order"
            );
        }

        String otp =
                String.valueOf(
                        100000 + random.nextInt(900000)
                );

        // Repeated arrival events must not regenerate
        // the existing customer's OTP.

        jdbc.update(
                """
                INSERT INTO delivery_confirmations (
                    order_id,
                    rider_id,
                    otp,
                    arrived_at
                )
                VALUES (?, ?, ?, clock_timestamp())
                ON CONFLICT (order_id)
                DO UPDATE SET
                    rider_id = EXCLUDED.rider_id,
                    otp = EXCLUDED.otp,
                    arrived_at = EXCLUDED.arrived_at,
                    expires_at = EXCLUDED.expires_at
                WHERE delivery_confirmations.rider_id
                      <> EXCLUDED.rider_id
                  AND delivery_confirmations.verified_at IS NULL
                  AND delivery_confirmations.expired_at IS NULL
                """,
                orderId,
                riderId,
                otp
        );
    }

    // =====================================================
    // CUSTOMER DELIVERY CONFIRMATION DETAILS
    // =====================================================

    @Transactional(readOnly = true)
    public ConfirmationResponse getConfirmation(
            UUID orderId,
            Jwt jwt
    ) {

        Order order =
                orderRepository.findById(orderId)
                        .orElseThrow(() ->
                                notFound("Order not found")
                        );

        authorizationService.validateHistoryAccess(
                order,
                jwt
        );

        return readConfirmation(order);
    }

    // =====================================================
    // VERIFY OTP AND COMPLETE ORDER
    // =====================================================

    @Transactional
    public ConfirmationResponse verify(
            UUID orderId,
            String otp,
            Jwt jwt
    ) {
        Order order =
                findLockedOrder(orderId);

        authorizationService.validateHistoryAccess(
                order,
                jwt
        );

        ConfirmationResponse confirmation =
                readConfirmation(order);

        // Idempotent completion. A repeated request
        // never releases rider capacity twice.

        if (confirmation.verified()
                && order.getStatus() == OrderStatus.DELIVERED) {

            return confirmation;
        }

        if (!confirmation.verified()
                && (confirmation.deadlinePassed()
                    || confirmation.expiredAt() != null)) {

            throw conflict(
                    "Delivery confirmation expired. No simulated payment refund applies."
            );
        }

        if (!confirmation.arrived()
                || order.getStatus() != OrderStatus.PICKED_UP) {

            throw conflict(
                    "Your delivery has not arrived yet"
            );
        }

        if (!requiresDemoConfirmation(order)) {

            throw conflict(
                    "Delivery confirmation is not enabled for this order"
            );
        }

        if (otp == null
                || !otp.matches("[0-9]{6}")) {

            throw badRequest(
                    "Enter a valid six-digit OTP"
            );
        }

        if (!Objects.equals(
                otp,
                confirmation.otp()
        )) {

            throw badRequest(
                    "Incorrect delivery OTP"
            );
        }

        User rider =
                userRepository
                        .findById(order.getRiderId())
                        .orElseThrow(() ->
                                notFound("Assigned rider not found")
                        );

        if (rider.getRole() != Role.RIDER) {

            throw conflict(
                    "Assigned account is not a rider"
            );
        }

        Jwt riderJwt =
                jwtDecoder.decode(
                        jwtService.generateToken(rider)
                );

        int updated = jdbc.update(
                """
                UPDATE delivery_confirmations
                SET verified_at = clock_timestamp()
                WHERE order_id = ?
                  AND rider_id = ?
                  AND otp = ?
                  AND verified_at IS NULL
                  AND expired_at IS NULL
                  AND expires_at > clock_timestamp()
                """,
                orderId,
                order.getRiderId(),
                otp
        );

        if (updated != 1) {

            throw conflict(
                    "Delivery confirmation could not be updated"
            );
        }

        // OTP verification and order delivery are
        // performed in the same transaction.

        orderService.updateStatus(
                orderId,
                OrderStatus.DELIVERED,
                riderJwt
        );

        return readConfirmation(order);
    }

    // =====================================================
    // DEMO DELIVERY VERIFICATION
    // =====================================================

    private boolean requiresDemoConfirmation(
            Order order
    ) {
        if (!order.isAutoManaged()
                || order.getRiderId() == null) {

            return false;
        }

        Boolean required =
                jdbc.queryForObject(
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

        return Boolean.TRUE.equals(required);
    }

    // =====================================================
    // READ CONFIRMATION AND RIDER NAME
    // =====================================================

    private ConfirmationResponse readConfirmation(Order order) {

        String riderName = order.getRiderId() == null
                ? null
                : userRepository.findById(order.getRiderId())
                    .map(User::getName)
                    .orElse(null);

        if (order.getRiderId() == null) {
            return emptyConfirmation(order, riderName);
        }

        return jdbc.query(
                """
                SELECT
                    otp,
                    arrived_at,
                    verified_at,
                    expires_at,
                    expired_at,
                    expires_at <= clock_timestamp() AS deadline_passed,
                    clock_timestamp() AS server_now
                FROM delivery_confirmations
                WHERE order_id = ?
                  AND rider_id = ?
                """,
                (rs, rowNum) -> {

                    OffsetDateTime arrivedAt = rs.getObject(
                            "arrived_at", OffsetDateTime.class);

                    OffsetDateTime verifiedAt = rs.getObject(
                            "verified_at", OffsetDateTime.class);

                    OffsetDateTime expiresAt = rs.getObject(
                            "expires_at", OffsetDateTime.class);

                    OffsetDateTime expiredAt = rs.getObject(
                            "expired_at", OffsetDateTime.class);

                    OffsetDateTime serverNow = rs.getObject(
                            "server_now", OffsetDateTime.class);

                    boolean verified = verifiedAt != null;
                    boolean deadlinePassed = !verified
                            && rs.getBoolean("deadline_passed");

                    String visibleOtp = !verified
                            && !deadlinePassed
                            && expiredAt == null
                            && order.getStatus() == OrderStatus.PICKED_UP
                            ? rs.getString("otp")
                            : null;

                    return new ConfirmationResponse(
                            order.getId(),
                            true,
                            verified,
                            visibleOtp,
                            arrivedAt,
                            verifiedAt,
                            order.getRiderId(),
                            riderName,
                            order.getStatus(),
                            expiresAt,
                            expiredAt,
                            deadlinePassed,
                            serverNow,
                            order.getCancellationReason()
                    );
                },
                order.getId(),
                order.getRiderId()
        ).stream().findFirst().orElseGet(
                () -> emptyConfirmation(order, riderName)
        );
    }

    private ConfirmationResponse emptyConfirmation(
            Order order, String riderName) {

        return new ConfirmationResponse(
                order.getId(),
                false,
                false,
                null,
                null,
                null,
                order.getRiderId(),
                riderName,
                order.getStatus(),
                null,
                null,
                false,
                OffsetDateTime.now(),
                order.getCancellationReason()
        );
    }

    private Order findLockedOrder(
            UUID orderId
    ) {
        return orderRepository
                .findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        notFound("Order not found")
                );
    }

    private ResponseStatusException badRequest(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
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

    private ResponseStatusException notFound(
            String message
    ) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    // =====================================================
    // CUSTOMER CONFIRMATION RESPONSE
    // =====================================================

    public record ConfirmationResponse(
            UUID orderId,
            boolean arrived,
            boolean verified,
            String otp,
            OffsetDateTime arrivedAt,
            OffsetDateTime verifiedAt,
            UUID riderId,
            String riderName,
            OrderStatus status,
            OffsetDateTime expiresAt,
            OffsetDateTime expiredAt,
            boolean deadlinePassed,
            OffsetDateTime serverNow,
            String cancellationReason
    ) {
    }
}