package Tomato_live.kitchen;

import Tomato_live.notification.NotificationService;
import Tomato_live.notification.NotificationType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KitchenAutomationServiceCoverageTest {

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private NotificationService notifications;

    private KitchenAutomationService service;

    private UUID orderId;
    private UUID customerId;
    private UUID restaurantId;

    @BeforeEach
    void setUp() {

        service = new KitchenAutomationService(
                jdbc,
                notifications
        );

        orderId = UUID.randomUUID();
        customerId = UUID.randomUUID();
        restaurantId = UUID.randomUUID();
    }

    @Test
    void shouldAcceptPaidOrderUsingPreparationPlan()
            throws Exception {

        prepareKitchenOrder(120, 60);

        when(jdbc.update(
                contains("status = 'ACCEPTED'"),
                eq(120),
                eq(orderId)
        )).thenReturn(1);

        assertEquals(
                1,
                service.acceptPaidOrders(20)
        );

        verify(notifications).createNotification(
                eq(customerId),
                eq(NotificationType.RESTAURANT_ACCEPTED),
                anyString(),
                anyString(),
                eq(orderId),
                eq("RESTAURANT_ACCEPTED:" + orderId)
        );
    }

    @Test
    void shouldApplyMinimumPreparationTime()
            throws Exception {

        prepareKitchenOrder(1, 60);

        when(jdbc.update(
                contains("status = 'ACCEPTED'"),
                eq(5),
                eq(orderId)
        )).thenReturn(1);

        assertEquals(
                1,
                service.acceptPaidOrders(20)
        );
    }

    @Test
    void shouldCalculatePreparationTimeUsingWorkload()
            throws Exception {

        prepareKitchenOrder(null, 60);

        when(jdbc.queryForObject(
                anyString(),
                eq(Long.class),
                eq(restaurantId)
        )).thenReturn(3L);

        when(jdbc.update(
                contains("status = 'ACCEPTED'"),
                eq(150),
                eq(orderId)
        )).thenReturn(1);

        assertEquals(
                1,
                service.acceptPaidOrders(20)
        );
    }

    @Test
    void shouldCapAdditionalPreparationDelay()
            throws Exception {

        prepareKitchenOrder(null, 60);

        when(jdbc.queryForObject(
                anyString(),
                eq(Long.class),
                eq(restaurantId)
        )).thenReturn(100L);

        when(jdbc.update(
                contains("status = 'ACCEPTED'"),
                eq(960),
                eq(orderId)
        )).thenReturn(1);

        assertEquals(
                1,
                service.acceptPaidOrders(20)
        );
    }

    @Test
    void shouldSkipOrderWhenAcceptanceUpdateFails()
            throws Exception {

        prepareKitchenOrder(120, 60);

        when(jdbc.update(
                contains("status = 'ACCEPTED'"),
                eq(120),
                eq(orderId)
        )).thenReturn(0);

        assertEquals(
                0,
                service.acceptPaidOrders(20)
        );

        verifyNoInteractions(notifications);
    }

    @Test
    void shouldHandleNoPaidOrders() {

        assertEquals(
                0,
                service.acceptPaidOrders(20)
        );

        verifyNoInteractions(notifications);
    }

    @Test
    void shouldMarkPreparedOrderReadyAndEnqueueDispatch()
            throws Exception {

        prepareReadyOrder();

        when(jdbc.update(
                contains("status = 'READY'"),
                eq(orderId)
        )).thenReturn(1);

        when(jdbc.update(
                contains("INSERT INTO dispatch_jobs"),
                eq(orderId)
        )).thenReturn(1);

        assertEquals(
                1,
                service.completePreparedOrders(20)
        );

        var sequence = inOrder(jdbc, notifications);

        sequence.verify(jdbc).update(
                contains("status = 'READY'"),
                eq(orderId)
        );

        sequence.verify(jdbc).update(
                contains("INSERT INTO dispatch_jobs"),
                eq(orderId)
        );

        sequence.verify(notifications).createNotification(
                eq(customerId),
                eq(NotificationType.FOOD_READY),
                anyString(),
                anyString(),
                eq(orderId),
                eq("FOOD_READY:" + orderId)
        );
    }

    @Test
    void shouldNotEnqueueDispatchAfterFailedReadyUpdate()
            throws Exception {

        prepareReadyOrder();

        when(jdbc.update(
                contains("status = 'READY'"),
                eq(orderId)
        )).thenReturn(0);

        assertEquals(
                0,
                service.completePreparedOrders(20)
        );

        verify(jdbc, never()).update(
                contains("INSERT INTO dispatch_jobs"),
                eq(orderId)
        );

        verifyNoInteractions(notifications);
    }

    @Test
    void shouldClampBatchSizeToMaximum() {

        service.acceptPaidOrders(10000);

        verify(jdbc).query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(500)
        );
    }

    @Test
    void shouldClampBatchSizeToMinimum() {

        service.completePreparedOrders(0);

        verify(jdbc).query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(1)
        );
    }

    private void prepareKitchenOrder(
            Integer plannedSeconds,
            int defaultSeconds
    ) throws Exception {

        ResultSet rs = mock(ResultSet.class);

        when(rs.getObject("id", UUID.class))
                .thenReturn(orderId);

        when(rs.getObject("customer_id", UUID.class))
                .thenReturn(customerId);

        when(rs.getObject("restaurant_id", UUID.class))
                .thenReturn(restaurantId);

        when(rs.getObject(
                "planned_preparation_seconds",
                Integer.class
        )).thenReturn(plannedSeconds);

        when(rs.getInt("default_prep_seconds"))
                .thenReturn(defaultSeconds);

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(20)
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return List.of(
                    mapper.mapRow(rs, 0)
            );
        });
    }

    private void prepareReadyOrder()
            throws Exception {

        ResultSet rs = mock(ResultSet.class);

        when(rs.getObject("id", UUID.class))
                .thenReturn(orderId);

        when(rs.getObject("customer_id", UUID.class))
                .thenReturn(customerId);

        when(jdbc.query(
                anyString(),
                ArgumentMatchers.<RowMapper<Object>>any(),
                eq(20)
        )).thenAnswer(invocation -> {

            RowMapper<?> mapper =
                    invocation.getArgument(1);

            return List.of(
                    mapper.mapRow(rs, 0)
            );
        });
    }
}