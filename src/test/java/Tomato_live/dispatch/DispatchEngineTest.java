package Tomato_live.dispatch;

import Tomato_live.dispatch.optimization.BatchingPolicyService;
import Tomato_live.dispatch.optimization.DispatchOptimizationProperties;
import Tomato_live.dispatch.optimization.SurgeDetectionService;

import Tomato_live.order.Order;
import Tomato_live.order.OrderRepository;
import Tomato_live.order.OrderStatus;

import Tomato_live.rider.RiderProfileRepository;
import Tomato_live.rider.RiderLocationService;

import Tomato_live.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DispatchEngineTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private RiderProfileRepository riderRepository;

    @Mock
    private RiderOfferRepository offerRepository;

    @Mock
    private DispatchJobRepository jobRepository;

    @Mock
    private RiderLocationService locationService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DispatchOptimizationProperties optimization;

    @Mock
    private BatchingPolicyService batching;

    @Mock
    private SurgeDetectionService surgeService;

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private Order order;

    private DispatchEngine engine;

    private UUID orderId;

    @BeforeEach
    void setUp() {

        orderId = UUID.randomUUID();

        engine = new DispatchEngine(
                orderRepository,
                riderRepository,
                offerRepository,
                jobRepository,
                locationService,
                userRepository,
                optimization,
                batching,
                surgeService,
                jdbc,
                5.0,
                30
        );
    }

    @Test
    void shouldIgnoreMissingOrder() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.empty());

        engine.processOrder(orderId);

        verifyNoInteractions(
                jobRepository,
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldIgnoreMissingDispatchJob() {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(jobRepository.findById(orderId))
                .thenReturn(Optional.empty());

        engine.processOrder(orderId);

        verifyNoInteractions(
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldIgnoreCompletedDispatchJob() {

        DispatchJob job = new DispatchJob(orderId);

        job.complete(Instant.now());

        mockOrderAndJob(job);

        engine.processOrder(orderId);

        assertTrue(job.isCompleted());

        verifyNoInteractions(
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldIgnoreJobBeforeRetryTime() {

        DispatchJob job = new DispatchJob(orderId);

        job.scheduleNextAttempt(
                Instant.now().plusSeconds(300),
                "WAITING"
        );

        mockOrderAndJob(job);

        engine.processOrder(orderId);

        assertEquals(0, job.getAttemptCount());

        verifyNoInteractions(
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldCompleteJobForAlreadyAssignedOrder() {

        DispatchJob job = new DispatchJob(orderId);

        mockOrderAndJob(job);

        when(order.getRiderId())
                .thenReturn(UUID.randomUUID());

        engine.processOrder(orderId);

        assertTrue(job.isCompleted());

        verifyNoInteractions(
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldNotDispatchOrderBeforeReady() {

        DispatchJob job = new DispatchJob(orderId);

        mockOrderAndJob(job);

        when(order.getStatus())
                .thenReturn(OrderStatus.ACCEPTED);

        engine.processOrder(orderId);

        assertTrue(job.isCompleted());

        verifyNoInteractions(
                riderRepository,
                offerRepository,
                locationService
        );
    }

    @Test
    void shouldWaitForExistingPendingOffer() {

        DispatchJob job = new DispatchJob(orderId);

        mockOrderAndJob(job);

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        RiderOffer offer = new RiderOffer(
                orderId,
                UUID.randomUUID(),
                Instant.now(),
                30
        );

        when(offerRepository.findActiveOfferForUpdate(
                orderId,
                OfferStatus.PENDING
        )).thenReturn(Optional.of(offer));

        engine.processOrder(orderId);

        assertEquals(
                offer.getExpiresAt(),
                job.getNextAttemptAt()
        );

        assertEquals(0, job.getAttemptCount());

        verifyNoInteractions(
                riderRepository,
                locationService
        );

        verify(offerRepository, never())
                .saveAndFlush(any());
    }

    @Test
    void shouldScheduleRetryAfterProcessingFailure() {

        DispatchJob job = new DispatchJob(orderId);

        mockOrderAndJob(job);

        when(order.getStatus())
                .thenReturn(OrderStatus.READY);

        engine.retryAfterFailure(orderId);

        assertEquals(1, job.getAttemptCount());

        assertFalse(job.isCompleted());

        assertEquals(
                "DISPATCH_PROCESSING_FAILURE",
                job.getLastError()
        );

        assertTrue(
                job.getNextAttemptAt().isAfter(Instant.now())
        );
    }

    private void mockOrderAndJob(DispatchJob job) {

        when(orderRepository.findByIdForUpdate(orderId))
                .thenReturn(Optional.of(order));

        when(jobRepository.findById(orderId))
                .thenReturn(Optional.of(job));
    }
}