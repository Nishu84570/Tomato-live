package Tomato_live.support;

import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.tracking.TrackingService;
import Tomato_live.tracking.dto.TrackingResponse;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.UUID;


@Service
public class OrderSupportTools {

    private final TrackingService trackingService;

    private final OrderAuthorizationService
            authorizationService;

    private final JdbcTemplate jdbc;


    public OrderSupportTools(

            TrackingService trackingService,

            OrderAuthorizationService authorizationService,

            JdbcTemplate jdbc

    ) {

        this.trackingService = trackingService;

        this.authorizationService = authorizationService;

        this.jdbc = jdbc;
    }


    // =====================================================
    // RESOLVE REQUESTED ORDER
    // =====================================================

    @Transactional(readOnly = true)
    public UUID resolveOrderId(

            UUID requestedOrderId,

            Jwt jwt

    ) {

        validateSupportRole(jwt);


        if (requestedOrderId != null) {

            return requestedOrderId;
        }


        // Implicit order selection is customer-only.

        UUID customerId =

                authorizationService.requireCustomer(jwt);


        String sql = """
                SELECT id

                FROM orders

                WHERE customer_id = ?

                  AND hidden_at IS NULL

                ORDER BY

                    CASE

                        WHEN status IN (

                            'DELIVERED',

                            'CANCELLED'

                        ) THEN 1

                        ELSE 0

                    END,

                    created_at DESC,

                    id DESC

                LIMIT 1
                """;


        return jdbc.query(

                sql,

                (rs, rowNum) ->

                        rs.getObject("id", UUID.class),

                customerId

        ).stream()

                .findFirst()

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "No orders were found"
                        )
                );
    }


    // =====================================================
    // FETCH AUTHORIZED ORDER FACTS
    // =====================================================

    @Transactional(

            readOnly = true,

            isolation = Isolation.REPEATABLE_READ
    )
    public OrderFacts getOrderFacts(

            UUID requestedOrderId,

            Jwt jwt

    ) {

        UUID orderId = resolveOrderId(

                requestedOrderId,

                jwt
        );


        // Existing tracking service performs order ownership
        // and role authorization.

        TrackingResponse tracking =

                trackingService.getTracking(

                        orderId,

                        jwt
                );


        // Retrieve actual lifecycle timestamps.

        String sql = """
                SELECT

                    o.created_at,

                    o.accepted_at,

                    o.ready_at,

                    o.picked_up_at,

                    o.preparation_due_at,

                    COALESCE(

                        w.paid_at,

                        p.processed_at

                    ) AS paid_at

                FROM orders o

                LEFT JOIN wallet_order_payments w

                    ON w.order_id = o.id

                LEFT JOIN payment_webhook_events p

                    ON p.order_id = o.id

                WHERE o.id = ?
                """;


        OrderTimeline timeline = jdbc.queryForObject(

                sql,

                (rs, rowNum) ->

                        new OrderTimeline(

                                readInstant(

                                        rs,

                                        "created_at"
                                ),

                                readInstant(

                                        rs,

                                        "paid_at"
                                ),

                                readInstant(

                                        rs,

                                        "accepted_at"
                                ),

                                readInstant(

                                        rs,

                                        "ready_at"
                                ),

                                readInstant(

                                        rs,

                                        "picked_up_at"
                                ),

                                readInstant(

                                        rs,

                                        "preparation_due_at"
                                )
                        ),

                orderId
        );


        if (timeline == null) {

            throw new ResponseStatusException(

                    HttpStatus.NOT_FOUND,

                    "Order timeline not found"
            );
        }


        Boolean riderOnline =

                tracking.riderLocation() == null

                        ? null

                        : tracking.riderLocation().online();


        // Expose only necessary order information to the AI.

        return new OrderFacts(

                orderId,

                tracking.status(),

                tracking.paymentStatus(),

                tracking.etaMinutes(),

                tracking.estimatedDeliveryAt(),

                tracking.riderId() != null,

                riderOnline,

                timeline.createdAt(),

                timeline.paidAt(),

                timeline.acceptedAt(),

                timeline.readyAt(),

                timeline.pickedUpAt(),

                timeline.preparationDueAt(),

                tracking.eventTime() == null

                        ? Instant.now()

                        : tracking.eventTime()
        );
    }


    // =====================================================
    // AUTHORIZE SUPPORT ROLE
    // =====================================================

    private void validateSupportRole(Jwt jwt) {

        if (jwt == null) {

            throw new ResponseStatusException(

                    HttpStatus.UNAUTHORIZED,

                    "Authentication required"
            );
        }


        String role = jwt.getClaimAsString("role");


        if (!"CUSTOMER".equals(role)

                && !"ADMIN".equals(role)) {

            throw new ResponseStatusException(

                    HttpStatus.FORBIDDEN,

                    "You cannot access order support tools"
            );
        }
    }


    // =====================================================
    // READ UTC TIMESTAMP
    // =====================================================

    private Instant readInstant(

            ResultSet rs,

            String column

    ) throws SQLException {

        OffsetDateTime timestamp = rs.getObject(

                column,

                OffsetDateTime.class
        );


        return timestamp == null

                ? null

                : timestamp.toInstant();
    }


    // =====================================================
    // INTERNAL ORDER TIMELINE
    // =====================================================

    private record OrderTimeline(

            Instant createdAt,

            Instant paidAt,

            Instant acceptedAt,

            Instant readyAt,

            Instant pickedUpAt,

            Instant preparationDueAt

    ) {
    }


    // =====================================================
    // SAFE DATA EXPOSED TO THE AI
    // =====================================================

    public record OrderFacts(

            UUID orderId,

            OrderStatus status,

            PaymentStatus paymentStatus,

            Integer etaMinutes,

            Instant estimatedDeliveryAt,

            boolean riderAssigned,

            Boolean riderOnline,

            Instant createdAt,

            Instant paidAt,

            Instant acceptedAt,

            Instant readyAt,

            Instant pickedUpAt,

            Instant preparationDueAt,

            Instant observedAt

    ) {
    }
}