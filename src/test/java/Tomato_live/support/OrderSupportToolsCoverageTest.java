package Tomato_live.support;

import Tomato_live.order.OrderAuthorizationService;
import Tomato_live.order.OrderStatus;
import Tomato_live.order.PaymentStatus;

import Tomato_live.tracking.TrackingService;
import Tomato_live.tracking.dto.TrackingResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentMatchers;

import org.springframework.http.HttpStatus;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderSupportToolsCoverageTest {

    private static final Instant NOW =
            Instant.parse("2026-12-22T10:00:00Z");

    private final UUID customerId = UUID.randomUUID();

    private final UUID orderId = UUID.randomUUID();

    private final UUID riderId = UUID.randomUUID();

    private TrackingService trackingService;

    private JdbcTemplate jdbc;

    private OrderSupportTools tools;

    @BeforeEach
    void setUp() {

        trackingService = mock(TrackingService.class);

        jdbc = mock(JdbcTemplate.class);

        tools = new OrderSupportTools(

                trackingService,

                new OrderAuthorizationService(),

                jdbc
        );
    }

    @Test
    void shouldResolveExplicitCustomerOrderId() {

        Jwt customer = jwt(customerId, "CUSTOMER");

        UUID resolved = tools.resolveOrderId(
                orderId,
                customer
        );

        assertEquals(orderId, resolved);

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldAllowAdminToResolveExplicitOrder() {

        Jwt admin = jwt(UUID.randomUUID(), "ADMIN");

        assertEquals(

                orderId,

                tools.resolveOrderId(orderId, admin)
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldRejectUnauthenticatedSupportRequest() {

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.resolveOrderId(orderId, null)
        );

        assertEquals(
                HttpStatus.UNAUTHORIZED,
                exception.getStatusCode()
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldRejectRiderFromCustomerSupportTools() {

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.resolveOrderId(

                        orderId,

                        jwt(riderId, "RIDER")
                )
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verifyNoInteractions(jdbc);

        verifyNoInteractions(trackingService);
    }

    @Test
    void shouldRejectRestaurantFromCustomerSupportTools() {

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.resolveOrderId(

                        orderId,

                        jwt(UUID.randomUUID(), "RESTAURANT")
                )
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldRejectImplicitOrderLookupForAdmin() {

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.resolveOrderId(

                        null,

                        jwt(UUID.randomUUID(), "ADMIN")
                )
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldResolveLatestVisibleCustomerOrder()
            throws Exception {

        ResultSet row = mock(ResultSet.class);

        when(row.getObject("id", UUID.class))
                .thenReturn(orderId);

        when(jdbc.query(

                anyString(),

                ArgumentMatchers.<RowMapper<UUID>>any(),

                eq(customerId)

        )).thenAnswer(invocation -> {

            String sql = invocation.getArgument(0);

            assertTrue(sql.contains("customer_id = ?"));

            assertTrue(sql.contains("hidden_at IS NULL"));

            assertTrue(sql.contains("LIMIT 1"));

            RowMapper<UUID> mapper =
                    invocation.getArgument(1);

            return List.of(mapper.mapRow(row, 0));
        });

        UUID result = tools.resolveOrderId(

                null,

                jwt(customerId, "CUSTOMER")
        );

        assertEquals(orderId, result);
    }

    @Test
    void shouldReturnNotFoundWhenCustomerHasNoVisibleOrders() {

        when(jdbc.query(

                anyString(),

                ArgumentMatchers.<RowMapper<UUID>>any(),

                eq(customerId)

        )).thenReturn(List.of());

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.resolveOrderId(

                        null,

                        jwt(customerId, "CUSTOMER")
                )
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    @Test
    void shouldEnforceTrackingAuthorizationBeforeTimelineQuery() {

        Jwt customer = jwt(customerId, "CUSTOMER");

        when(trackingService.getTracking(orderId, customer))

                .thenThrow(new ResponseStatusException(
                        HttpStatus.FORBIDDEN
                ));

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.getOrderFacts(orderId, customer)
        );

        assertEquals(
                HttpStatus.FORBIDDEN,
                exception.getStatusCode()
        );

        verifyNoInteractions(jdbc);
    }

    @Test
    void shouldReturnGroundedOrderFactsFromTrackingAndDatabase()
            throws Exception {

        Jwt customer = jwt(customerId, "CUSTOMER");

        var tracking = response(

                OrderStatus.PICKED_UP,

                riderId,

                new TrackingResponse.Location(

                        28.01,

                        77.0,

                        true,

                        NOW.toEpochMilli()
                ),

                NOW
        );

        when(trackingService.getTracking(orderId, customer))

                .thenReturn(tracking);

        stubTimeline();

        var facts = tools.getOrderFacts(orderId, customer);

        assertEquals(orderId, facts.orderId());

        assertEquals(
                OrderStatus.PICKED_UP,
                facts.status()
        );

        assertEquals(
                PaymentStatus.SUCCEEDED,
                facts.paymentStatus()
        );

        assertEquals(
                5,
                facts.etaMinutes().intValue()
        );

        assertTrue(facts.riderAssigned());

        assertEquals(Boolean.TRUE, facts.riderOnline());

        assertEquals(
                NOW.minusSeconds(1200),
                facts.createdAt()
        );

        assertEquals(
                NOW.minusSeconds(1100),
                facts.paidAt()
        );

        assertEquals(
                NOW.minusSeconds(100),
                facts.pickedUpAt()
        );

        assertEquals(NOW, facts.observedAt());
    }

    @Test
    void shouldPreserveUnknownRiderConnectivity()
            throws Exception {

        Jwt customer = jwt(customerId, "CUSTOMER");

        when(trackingService.getTracking(orderId, customer))

                .thenReturn(response(
                        OrderStatus.READY,
                        riderId,
                        null,
                        NOW
                ));

        stubTimeline();

        var facts = tools.getOrderFacts(
                orderId,
                customer
        );

        assertTrue(facts.riderAssigned());

        assertNull(facts.riderOnline());
    }

    @Test
    void shouldPreserveOfflineRiderInformation()
            throws Exception {

        Jwt customer = jwt(customerId, "CUSTOMER");

        when(trackingService.getTracking(orderId, customer))

                .thenReturn(response(

                        OrderStatus.PICKED_UP,

                        riderId,

                        new TrackingResponse.Location(

                                28.01,

                                77.0,

                                false,

                                NOW.minusSeconds(70).toEpochMilli()
                        ),

                        NOW
                ));

        stubTimeline();

        var facts = tools.getOrderFacts(
                orderId,
                customer
        );

        assertEquals(
                Boolean.FALSE,
                facts.riderOnline()
        );
    }

    @Test
    void shouldUseCurrentObservationTimeWhenEventTimeIsMissing()
            throws Exception {

        Jwt customer = jwt(customerId, "CUSTOMER");

        when(trackingService.getTracking(orderId, customer))

                .thenReturn(response(
                        OrderStatus.READY,
                        null,
                        null,
                        null
                ));

        stubTimeline();

        Instant before = Instant.now();

        var facts = tools.getOrderFacts(
                orderId,
                customer
        );

        Instant after = Instant.now();

        assertFalse(facts.riderAssigned());

        assertNull(facts.riderOnline());

        assertNotNull(facts.observedAt());

        assertFalse(facts.observedAt().isBefore(before));

        assertFalse(facts.observedAt().isAfter(after));
    }

    @Test
    void shouldReturnNotFoundWhenTimelineResultIsNull() {

        Jwt customer = jwt(customerId, "CUSTOMER");

        when(trackingService.getTracking(orderId, customer))

                .thenReturn(response(
                        OrderStatus.READY,
                        null,
                        null,
                        NOW
                ));

        when(jdbc.queryForObject(

                anyString(),

                ArgumentMatchers.<RowMapper<Object>>any(),

                eq(orderId)

        )).thenReturn(null);

        var exception = assertThrows(

                ResponseStatusException.class,

                () -> tools.getOrderFacts(orderId, customer)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    private void stubTimeline() throws Exception {

        ResultSet row = mock(ResultSet.class);

        when(row.getObject(
                "created_at",
                OffsetDateTime.class
        )).thenReturn(

                OffsetDateTime.parse(
                        NOW.minusSeconds(1200).toString()
                )
        );

        when(row.getObject(
                "paid_at",
                OffsetDateTime.class
        )).thenReturn(

                OffsetDateTime.parse(
                        NOW.minusSeconds(1100).toString()
                )
        );

        when(row.getObject(
                "picked_up_at",
                OffsetDateTime.class
        )).thenReturn(

                OffsetDateTime.parse(
                        NOW.minusSeconds(100).toString()
                )
        );

        when(jdbc.queryForObject(

                anyString(),

                ArgumentMatchers.<RowMapper<Object>>any(),

                eq(orderId)

        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return mapper.mapRow(row, 0);
        });
    }

    private TrackingResponse response(

            OrderStatus status,

            UUID rider,

            TrackingResponse.Location location,

            Instant observedAt

    ) {

        return new TrackingResponse(

                orderId,

                status,

                PaymentStatus.SUCCEEDED,

                rider,

                location,

                new TrackingResponse.LocationPoint(28.0, 77.0),

                new TrackingResponse.LocationPoint(28.02, 77.0),

                5,

                300L,

                1.5,

                NOW.plusSeconds(300),

                "LIVE_DELIVERY_ESTIMATE",

                null,

                NOW,

                observedAt
        );
    }

    private Jwt jwt(UUID actorId, String role) {

        return Jwt.withTokenValue("coverage-test-token")

                .header("alg", "HS256")

                .subject(actorId.toString())

                .claim("role", role)

                .issuedAt(NOW.minusSeconds(60))

                .expiresAt(NOW.plusSeconds(3600))

                .build();
    }
}